package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.consumer.discovery.DiscoverySources;
import com.tattvamedha.moms.consumer.dto.request.PatientRequest;
import com.tattvamedha.moms.consumer.dto.request.RegisterPatientRequest;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import com.tattvamedha.moms.consumer.service.PatientService;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Booking at a hospital of an organisation the patient has no record with yet. One app account works across
 * organisations: here the account gets its own record at the new organisation.
 *
 * <ul>
 *   <li>Records the account is already linked to in that organisation are offered first.</li>
 *   <li>Records found by the account's verified mobile/e-mail are offered to link (through the usual code check) —
 *       they are never linked automatically.</li>
 *   <li>Only when neither exists is a new record created, with the account's verified contact details (never contacts
 *       typed in the form), and linked to the account.</li>
 * </ul>
 */
@Service
public class OnlineRegistrationService {

    private static final Logger log = LoggerFactory.getLogger(OnlineRegistrationService.class);

    public record RegisterRequest(UUID hospitalId, String firstName, String lastName, Gender gender, LocalDate dateOfBirth,
                                  String relationship) {
    }

    private final JdbcTemplate jdbc;
    private final PatientAppLinkService links;
    private final PatientLinkNotices notices;
    private final PatientService patients;
    private final ScopeResolver scopes;
    private final DiscoverySources discovery;
    private final AuditPublisher audit;

    public OnlineRegistrationService(JdbcTemplate jdbc, PatientAppLinkService links, PatientLinkNotices notices, PatientService patients,
                                     ScopeResolver scopes, DiscoverySources discovery, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.links = links;
        this.notices = notices;
        this.patients = patients;
        this.scopes = scopes;
        this.discovery = discovery;
        this.audit = audit;
    }

    /** "Who is this appointment for?" at this hospital: linked records there, records to link, and whether a new one can be made. */
    @Transactional(readOnly = true)
    public Map<String, Object> bookingContext(UUID hospitalId) {
        Map<String, Object> settings = settings(hospitalId);
        UUID tenant = DiscoveryIds.uuid(settings.get("tenantId"));
        List<PatientAppLinkService.LinkedPatient> mine = links.mine().stream().filter(l -> tenant.equals(l.tenantId())).toList();
        List<PatientAppLinkService.FoundRecord> found = links.foundByMyContacts().stream().filter(r -> tenant.equals(r.tenantId())).toList();
        PatientLinkNotices.AppContacts contacts = notices.verifiedContacts(currentUser());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hospitalId", hospitalId);
        out.put("tenantId", tenant);
        out.put("organisationName", notices.organisationName(tenant));
        out.put("onlineBooking", Boolean.TRUE.equals(settings.get("onlineBooking")));
        out.put("onlinePayment", Boolean.TRUE.equals(settings.get("onlinePayment")));
        out.put("paymentRequired", Boolean.TRUE.equals(settings.get("paymentRequired")));
        out.put("cancellationPolicy", settings.get("cancellationPolicy"));
        out.put("patients", mine);
        out.put("foundRecords", found);
        out.put("hasSelf", mine.stream().anyMatch(l -> "SELF".equals(l.relationship())));
        out.put("canRegister", !contacts.isEmpty());
        out.put("contact", contacts.mobile() != null ? PatientLinkNotices.maskMobile(contacts.mobile())
                : contacts.email() == null ? null : PatientLinkNotices.maskEmail(contacts.email()));
        return out;
    }

    @Transactional
    public PatientAppLinkService.LinkedPatient register(RegisterRequest r) {
        UUID user = currentUser();
        if (r == null || r.hospitalId() == null) throw new BusinessRuleException("HOSPITAL_REQUIRED", "Choose the hospital.");
        String first = name(r.firstName(), "First name", true);
        String last = name(r.lastName(), "Last name", false);
        if (r.gender() == null) throw new BusinessRuleException("GENDER_REQUIRED", "Choose the gender.");
        if (r.dateOfBirth() == null || r.dateOfBirth().isAfter(LocalDate.now()) || r.dateOfBirth().isBefore(LocalDate.now().minusYears(120))) {
            throw new BusinessRuleException("DATE_OF_BIRTH_REQUIRED", "Enter a valid date of birth.");
        }
        String rel = r.relationship() == null || r.relationship().isBlank() ? "SELF" : r.relationship().trim().toUpperCase(Locale.ROOT);
        if (!rel.equals("SELF") && !rel.equals("GUARDIAN")) throw new BusinessRuleException("RELATIONSHIP_INVALID", "Choose yourself or a family member.");

        Map<String, Object> settings = settings(r.hospitalId());
        if (!Boolean.TRUE.equals(settings.get("onlineBooking"))) {
            throw new BusinessRuleException("ONLINE_BOOKING_OFF", "This hospital does not take online bookings at the moment.");
        }
        UUID tenant = DiscoveryIds.uuid(settings.get("tenantId"));
        PatientLinkNotices.AppContacts contacts = notices.verifiedContacts(user);
        if (contacts.isEmpty()) {
            throw new BusinessRuleException("VERIFIED_CONTACT_REQUIRED", "Verify your mobile number or e-mail in your account first.");
        }
        List<PatientAppLinkService.LinkedPatient> mine = links.mine().stream().filter(l -> tenant.equals(l.tenantId())).toList();
        if ("SELF".equals(rel) && mine.stream().anyMatch(l -> "SELF".equals(l.relationship()))) {
            throw new DuplicateResourceException("ALREADY_REGISTERED", "You already have a record with this hospital. Choose it to book.");
        }
        // Same person already linked as family (same name and date of birth): use that record.
        boolean sameLinked = mine.stream().anyMatch(l -> Objects.equals(l.dateOfBirth(), r.dateOfBirth())
                && l.displayName() != null && l.displayName().toLowerCase(Locale.ROOT).startsWith(first.toLowerCase(Locale.ROOT)));
        if (sameLinked) {
            throw new DuplicateResourceException("ALREADY_REGISTERED", "This person already has a record linked to your account here. Choose it to book.");
        }
        // Existing records with the account's verified contacts: offered for linking, never linked or duplicated silently.
        boolean found = jdbc.queryForObject("""
                SELECT count(*) FROM patients p WHERE p.tenant_id = ? AND p.status = 'ACTIVE'
                  AND (p.mobile = ? OR lower(p.email) = ?) AND lower(p.first_name) = lower(?) AND p.date_of_birth = ?""",
                Integer.class, tenant, contacts.mobile(), contacts.email() == null ? null : contacts.email().toLowerCase(Locale.ROOT), first,
                r.dateOfBirth()) > 0;
        if (found) {
            throw new DuplicateResourceException("RECORD_FOUND",
                    "This hospital already has a record for this person with your mobile or e-mail. Link it from 'Records found for you' instead.");
        }

        PatientRequest p = new PatientRequest(first, null, last, r.gender(), r.dateOfBirth(), false, null, null,
                contacts.mobile(), null, contacts.email(), null, null, null, null, null, null, null, null, null, null, null, null, null, false);
        com.tattvamedha.moms.consumer.dto.response.PatientView created;
        try {
            created = scopes.asPatientApp(r.hospitalId(), () -> patients.register(new RegisterPatientRequest(p, RegistrationType.ONLINE, false),
                    "online-reg:" + UUID.nameUUIDFromBytes((user + ":" + r.hospitalId() + ":" + first.toLowerCase(Locale.ROOT) + ":" + r.dateOfBirth())
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        } catch (DuplicateResourceException ex) {
            if ("POSSIBLE_DUPLICATE_PATIENT".equals(ex.getCode())) {
                throw new DuplicateResourceException("RECORD_MAY_EXIST",
                        "A similar record may already exist at this hospital. Please call or visit the hospital to book, so they can check it.");
            }
            throw ex;
        }
        UUID patientId = created.patient().id();
        PatientAppLinkService.createLink(jdbc, audit, notices, tenant, patientId, user, "ONLINE_REGISTRATION", rel,
                "SELF".equals(rel) ? "by the patient when booking online" : "by a family member or guardian when booking online");
        log.info("Patient registered online patientId={} hospitalId={} userId={}", patientId, r.hospitalId(), user);
        return links.mine().stream().filter(l -> l.patientId().equals(patientId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PATIENT_NOT_FOUND", "The new record could not be loaded."));
    }

    private Map<String, Object> settings(UUID hospitalId) {
        Map<String, Object> s = discovery.booking(hospitalId);
        if (s.isEmpty() || !Boolean.TRUE.equals(s.get("listed"))) {
            throw new ResourceNotFoundException("HOSPITAL_NOT_FOUND", "This hospital is not listed.");
        }
        return s;
    }

    private static String name(String v, String label, boolean required) {
        String t = v == null ? "" : v.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            if (required) throw new BusinessRuleException("NAME_REQUIRED", label + " is required.");
            return null;
        }
        if (t.length() > 80 || !t.matches("[\\p{L} .'-]+")) throw new BusinessRuleException("NAME_INVALID", "Enter a valid " + label.toLowerCase(Locale.ROOT) + ".");
        return t;
    }

    private static UUID currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        try {
            return UUID.fromString(auth.getName());
        } catch (RuntimeException e) {
            throw new MomsException(HttpStatus.FORBIDDEN, "APP_ACCOUNT_REQUIRED", "Sign in to the MOMS Patient app first.");
        }
    }

    /** UUID values arrive as strings from other services. */
    static final class DiscoveryIds {
        static UUID uuid(Object o) {
            return o == null ? null : o instanceof UUID u ? u : UUID.fromString(String.valueOf(o));
        }
    }
}
