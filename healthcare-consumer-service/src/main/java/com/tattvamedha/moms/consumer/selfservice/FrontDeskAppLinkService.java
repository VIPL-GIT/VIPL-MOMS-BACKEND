package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.RemoteHospitalDirectory.HospitalScope;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The front desk side of the Swastya patient app, for a patient registered at the staff member's hospital:
 * <ul>
 *   <li>see which app accounts can see this record, and whether an app account already uses the record's mobile/email;</li>
 *   <li>link the record to that app account after checking the patient in person (no code: the patient is at the desk);</li>
 *   <li>remove a link (for example a phone number that now belongs to someone else);</li>
 *   <li>send the patient an invitation to the app.</li>
 * </ul>
 * The app account is only ever the one that has verified the record's own mobile or email; staff cannot type another
 * number. Every change is audited, and the record's contacts are told when the record is linked.
 */
@Service
public class FrontDeskAppLinkService {

    private static final Logger log = LoggerFactory.getLogger(FrontDeskAppLinkService.class);

    private final JdbcTemplate jdbc;
    private final ScopeResolver scopes;
    private final PatientLinkNotices notices;
    private final AuditPublisher audit;
    private final InternalServiceClient services;
    private final String appUrl;

    public FrontDeskAppLinkService(JdbcTemplate jdbc, ScopeResolver scopes, PatientLinkNotices notices, AuditPublisher audit,
                                   InternalServiceClient services,
                                   @Value("${moms.patient-app.download-url:from your phone's app store}") String appUrl) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.notices = notices;
        this.audit = audit;
        this.services = services;
        this.appUrl = appUrl;
    }

    public record AppLink(UUID linkId, String accountName, String method, String relationship, Instant linkedAt) {
    }

    /** An app account that uses the record's mobile or email (masked name; never its contacts). */
    public record AppAccountMatch(String matchedBy, String maskedContact, String accountName, boolean alreadyLinked) {
    }

    public record AppStatus(List<AppLink> links, List<AppAccountMatch> accountsUsingContacts, List<String> inviteGoesTo) {
    }

    @Transactional(readOnly = true)
    public AppStatus status(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        Map<String, Object> p = registeredHere(scope, patientId);
        List<AppLink> links = jdbc.query("""
                SELECT id, verification_method, linked_at, user_account_id, relationship FROM patient_app_links
                WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE' ORDER BY linked_at""",
                (rs, i) -> new AppLink(rs.getObject(1, UUID.class), accountName(rs.getObject(4, UUID.class)), rs.getString(2),
                        rs.getString(5), rs.getTimestamp(3).toInstant()),
                scope.tenantId(), patientId);
        List<UUID> linkedUsers = jdbc.queryForList("""
                SELECT user_account_id FROM patient_app_links WHERE tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""",
                UUID.class, scope.tenantId(), patientId);
        List<AppAccountMatch> matches = new ArrayList<>();
        for (Candidate c : candidates(p)) {
            matches.add(new AppAccountMatch(c.matchedBy(), c.destination().masked(), maskName(c.account().displayName()),
                    linkedUsers.contains(c.account().userId())));
        }
        List<String> invite = PatientLinkNotices.destinations((String) p.get("mobile"), (String) p.get("email")).stream()
                .map(PatientLinkNotices.Destination::masked).toList();
        return new AppStatus(links, matches, invite);
    }

    /**
     * Links the record to the app account that uses the record's mobile ({@code matchedBy} MOBILE) or email (EMAIL).
     * The staff member confirms they checked the patient's identity in person.
     */
    @Transactional
    public AppStatus link(UUID patientId, String matchedBy, boolean identityChecked) {
        return link(patientId, matchedBy, identityChecked, "SELF");
    }

    @Transactional
    public AppStatus link(UUID patientId, String matchedBy, boolean identityChecked, String relationship) {
        String rel = PatientAppLinkService.relationship(relationship);
        Scope scope = scopes.hospitalScope();
        Map<String, Object> p = registeredHere(scope, patientId);
        if (!"ACTIVE".equals(p.get("status"))) {
            throw new BusinessRuleException("PATIENT_NOT_ACTIVE", "Only an active patient record can be linked to the app.");
        }
        if (!identityChecked) {
            throw new BusinessRuleException("IDENTITY_CHECK_REQUIRED",
                    "Check the patient's identity in person (photo ID or the patient card) before linking the app.");
        }
        List<Candidate> found = candidates(p);
        Candidate chosen = found.stream().filter(c -> matchedBy == null || c.matchedBy().equalsIgnoreCase(matchedBy)).findFirst()
                .orElseThrow(() -> new BusinessRuleException("NO_APP_ACCOUNT",
                        "No Swastya app account uses this record's mobile number or email yet. Send the patient an app invitation; "
                                + "after they sign up with that number or email, link again."));
        if ("SELF".equals(rel)) {
            Integer taken = jdbc.queryForObject("SELECT count(*) FROM patient_app_links WHERE patient_id = ? AND status = 'ACTIVE' AND relationship = 'SELF' AND user_account_id <> ?",
                    Integer.class, patientId, chosen.account().userId());
            if (taken != null && taken > 0) {
                throw new BusinessRuleException("LINK_SELF_TAKEN", "Another app account is already linked as this patient. Link this one as a family member or guardian.");
            }
        }
        UUID linkId = PatientAppLinkService.createLink(jdbc, audit, notices, scope.tenantId(), patientId, chosen.account().userId(),
                "FRONT_DESK", rel, "by the hospital front desk");
        if (linkId == null) {
            throw new BusinessRuleException("ALREADY_LINKED", "This record is already linked to that app account.");
        }
        log.info("Front desk linked patient to app account patientId={} linkId={} matchedBy={}", patientId, linkId, chosen.matchedBy());
        return status(patientId);
    }

    @Transactional
    public AppStatus unlink(UUID patientId, UUID linkId, String reason) {
        Scope scope = scopes.hospitalScope();
        registeredHere(scope, patientId);
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the link is removed (for example: the mobile number changed hands).");
        }
        int n = jdbc.update("""
                UPDATE patient_app_links SET status = 'REVOKED', revoked_at = now(), revoked_reason = ?, updated_at = now(), version = version + 1
                WHERE id = ? AND tenant_id = ? AND patient_id = ? AND status = 'ACTIVE'""",
                truncate("FRONT_DESK: " + reason.trim(), 100), linkId, scope.tenantId(), patientId);
        if (n == 0) {
            throw new ResourceNotFoundException("LINK_NOT_FOUND", "This app link was not found or was already removed.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_APP_UNLINKED", "Patient", patientId, patientId,
                "Patient app link removed at the front desk. Reason: " + reason.trim());
        return status(patientId);
    }

    @Transactional
    public List<String> invite(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        Map<String, Object> p = registeredHere(scope, patientId);
        List<PatientLinkNotices.Destination> to = PatientLinkNotices.destinations((String) p.get("mobile"), (String) p.get("email"));
        if (to.isEmpty()) {
            throw new BusinessRuleException("NO_CONTACT", "Add the patient's mobile number or email to the record first.");
        }
        notices.invitation(scope.tenantId(), patientId, to, hospitalName(scope.hospitalId()), (String) p.get("uhid"), appUrl);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PATIENT_APP_INVITED", "Patient", patientId, patientId,
                "Swastya app invitation sent to the record's contacts");
        return to.stream().map(PatientLinkNotices.Destination::masked).toList();
    }

    private record Candidate(String matchedBy, PatientLinkNotices.Destination destination, PatientLinkNotices.AppAccount account) {
    }

    /** App accounts that have verified the record's own mobile, then email. */
    private List<Candidate> candidates(Map<String, Object> p) {
        List<Candidate> out = new ArrayList<>();
        String mobile = (String) p.get("mobile");
        String email = (String) p.get("email");
        if (mobile != null && !mobile.isBlank()) {
            notices.appAccountsUsing(mobile.trim(), null).stream().findFirst()
                    .ifPresent(a -> out.add(new Candidate("MOBILE", new PatientLinkNotices.Destination("SMS", mobile.trim()), a)));
        }
        if (email != null && !email.isBlank()) {
            notices.appAccountsUsing(null, email.trim()).stream().findFirst()
                    .filter(a -> out.stream().noneMatch(c -> c.account().userId().equals(a.userId())))
                    .ifPresent(a -> out.add(new Candidate("EMAIL", new PatientLinkNotices.Destination("EMAIL", email.trim()), a)));
        }
        return out;
    }

    private Map<String, Object> registeredHere(Scope scope, UUID patientId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id, p.uhid, p.mobile, p.email, p.status FROM patients p
                JOIN patient_registrations r ON r.patient_id = p.id AND r.tenant_id = p.tenant_id
                WHERE p.id = ? AND p.tenant_id = ? AND r.hospital_id = ?""", patientId, scope.tenantId(), scope.hospitalId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Patient");
        }
        return rows.get(0);
    }

    /** The app account's name, masked ("L*** D."). Contacts are never shown to staff. */
    private String accountName(UUID userId) {
        try {
            return maskName(notices.verifiedContacts(userId).displayName());
        } catch (RuntimeException e) {
            return "App user";
        }
    }

    private String hospitalName(UUID hospitalId) {
        try {
            return services.getOptional("hospital-service", "/api/v1/internal/hospitals/" + hospitalId + "/scope", null, null,
                    new ParameterizedTypeReference<HospitalScope>() { }).map(HospitalScope::hospitalName).orElse("Your hospital");
        } catch (RuntimeException e) {
            return "Your hospital";
        }
    }

    /** "Lakshmi Devi" → "L*** D." */
    static String maskName(String displayName) {
        if (displayName == null || displayName.isBlank()) return "App user";
        String[] parts = displayName.trim().split("\\s+");
        return PatientLinkNotices.maskName(parts[0], parts.length > 1 ? parts[parts.length - 1] : null);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
