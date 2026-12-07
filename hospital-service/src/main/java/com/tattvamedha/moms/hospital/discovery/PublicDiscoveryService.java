package com.tattvamedha.moms.hospital.discovery;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.exception.ConflictException;
import com.tattvamedha.moms.hospital.exception.ForbiddenOperationException;
import com.tattvamedha.moms.hospital.exception.InvalidRequestException;
import com.tattvamedha.moms.hospital.exception.ResourceNotFoundException;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.service.HospitalAuditService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public profile, publication and online-booking settings of hospitals, and the published facility list that the
 * public discovery API (healthcare-consumer-service) is built from.
 *
 * <p>Layers (each can only narrow the one above): platform configuration ({@code moms.discovery.*}, cannot be changed
 * by any administrator) → organisation ({@code organisation_public_settings}) → hospital
 * ({@code hospital_public_profiles}). A hospital is published only when every layer allows it and it is ACTIVE.
 * Nothing is public by default. Every change is audited in the hospital audit trail.
 */
@Service
public class PublicDiscoveryService {

    private static final Pattern PHONE = Pattern.compile("^[+0-9 ()-]{6,30}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final JdbcTemplate jdbc;
    private final HospitalRepository hospitals;
    private final HospitalAccessGuard guard;
    private final HospitalAuditService audit;
    private final boolean platformDiscovery;
    private final boolean platformPayments;

    public PublicDiscoveryService(JdbcTemplate jdbc, HospitalRepository hospitals, HospitalAccessGuard guard, HospitalAuditService audit,
                                  @Value("${moms.discovery.public-enabled:true}") boolean platformDiscovery,
                                  @Value("${moms.discovery.online-payments-enabled:true}") boolean platformPayments) {
        this.jdbc = jdbc;
        this.hospitals = hospitals;
        this.guard = guard;
        this.audit = audit;
        this.platformDiscovery = platformDiscovery;
        this.platformPayments = platformPayments;
    }

    // ------------------------------------------------------------------------------------------- administration

    public record OrganisationSettings(boolean discoveryEnabled, boolean onlineBookingAllowed, boolean onlinePaymentAllowed) {
    }

    public record ProfileRequest(Boolean listed, Boolean onlineBookingEnabled, Boolean onlinePaymentEnabled, Boolean paymentRequired,
                                 Boolean onlineConsultationEnabled, Boolean showContacts, Boolean showFees, Boolean showAvailability,
                                 Boolean showImages, Boolean publishDepartments, Boolean publishDoctors, Boolean publishServices,
                                 String branchName, String locality, String about, List<String> facilities, Boolean emergencyServices,
                                 String emergencyPhone, String publicPhone, String publicEmail, List<UUID> imageFileIds,
                                 String cancellationPolicy, Long version) {
    }

    @Transactional(readOnly = true)
    public OrganisationSettings organisation(UUID tenantId) {
        List<OrganisationSettings> rows = jdbc.query("SELECT discovery_enabled, online_booking_allowed, online_payment_allowed "
                + "FROM organisation_public_settings WHERE tenant_id = ?", (rs, i) -> new OrganisationSettings(rs.getBoolean(1),
                rs.getBoolean(2), rs.getBoolean(3)), tenantId);
        return rows.isEmpty() ? new OrganisationSettings(false, false, false) : rows.get(0);
    }

    @Transactional
    public OrganisationSettings updateOrganisation(CurrentActor actor, OrganisationSettings s) {
        UUID tenant = actor.organizationId();
        if (tenant == null) throw new ForbiddenOperationException("Organisation settings are changed from an organisation account.");
        if (!actor.primeSuperAdmin() && !actor.has("tenant.configuration.manage")) {
            throw new ForbiddenOperationException("Organisation configuration authority is required");
        }
        boolean booking = s.discoveryEnabled() && s.onlineBookingAllowed();
        boolean payment = booking && s.onlinePaymentAllowed();
        OrganisationSettings before = organisation(tenant);
        jdbc.update("""
                INSERT INTO organisation_public_settings (tenant_id, discovery_enabled, online_booking_allowed, online_payment_allowed, updated_at, updated_by)
                VALUES (?, ?, ?, ?, NOW(), ?)
                ON CONFLICT (tenant_id) DO UPDATE SET discovery_enabled = EXCLUDED.discovery_enabled,
                  online_booking_allowed = EXCLUDED.online_booking_allowed, online_payment_allowed = EXCLUDED.online_payment_allowed,
                  updated_at = NOW(), updated_by = EXCLUDED.updated_by, version = organisation_public_settings.version + 1""",
                tenant, s.discoveryEnabled(), booking, payment, actor.userId());
        String change = "Organisation public settings: discovery " + before.discoveryEnabled() + "→" + s.discoveryEnabled()
                + ", online booking " + before.onlineBookingAllowed() + "→" + booking + ", online payment " + before.onlinePaymentAllowed() + "→" + payment;
        // The organisation's change is recorded in the trail of each of its hospitals (that is where admins look).
        for (Hospital h : hospitals.findAllByTenantIdAndDeletedFalse(tenant)) {
            audit.record(h, actor.userId(), "ORGANISATION_PUBLIC_SETTINGS_UPDATED", "OrganisationPublicSettings", null, change);
        }
        return new OrganisationSettings(s.discoveryEnabled(), booking, payment);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> profile(CurrentActor actor, UUID hospitalId) {
        Hospital h = hospitals.findByIdAndDeletedFalse(hospitalId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        guard.requireHospitalRead(actor, h);
        Map<String, Object> out = new LinkedHashMap<>(profileRow(hospitalId));
        out.put("organisation", organisation(h.getTenantId()));
        out.put("effective", effective(hospitalId));
        out.put("platform", Map.of("discoveryEnabled", platformDiscovery, "onlinePaymentsEnabled", platformPayments));
        return out;
    }

    @Transactional
    public Map<String, Object> updateProfile(CurrentActor actor, UUID hospitalId, ProfileRequest r) {
        Hospital h = hospitals.findByIdAndDeletedFalse(hospitalId).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        guard.requireHospitalRead(actor, h); // the controller checks hospital.profile.manage for this hospital
        Map<String, Object> before = profileRow(hospitalId);
        Long version = (Long) before.get("version");
        if (r.version() != null && version != null && !r.version().equals(version)) {
            throw new ConflictException("These settings were changed by someone else. Reload and try again.");
        }
        boolean listed = bool(r.listed(), before, "listed");
        boolean booking = listed && bool(r.onlineBookingEnabled(), before, "onlineBookingEnabled");
        boolean payment = booking && bool(r.onlinePaymentEnabled(), before, "onlinePaymentEnabled");
        boolean required = payment && bool(r.paymentRequired(), before, "paymentRequired");
        String emergencyPhone = text(r.emergencyPhone(), 30, "Emergency phone");
        String publicPhone = text(r.publicPhone(), 30, "Public phone");
        String publicEmail = text(r.publicEmail(), 200, "Public email");
        if (emergencyPhone != null && !PHONE.matcher(emergencyPhone).matches()) throw new InvalidRequestException("Enter a valid emergency phone number.");
        if (publicPhone != null && !PHONE.matcher(publicPhone).matches()) throw new InvalidRequestException("Enter a valid public phone number.");
        if (publicEmail != null && !EMAIL.matcher(publicEmail).matches()) throw new InvalidRequestException("Enter a valid public email address.");
        List<String> facilities = r.facilities() == null ? List.of() : r.facilities().stream().filter(Objects::nonNull)
                .map(String::trim).filter(f -> !f.isEmpty()).map(f -> f.replace(",", " ")).distinct().limit(20).toList();
        String facilitiesText = String.join(",", facilities);
        if (facilitiesText.length() > 1000) throw new InvalidRequestException("The facilities list is too long.");
        List<UUID> images = r.imageFileIds() == null ? List.of() : r.imageFileIds().stream().filter(Objects::nonNull).distinct().toList();
        if (images.size() > 6) throw new InvalidRequestException("Up to 6 hospital images can be published.");
        boolean newlyListed = listed && !Boolean.TRUE.equals(before.get("listed"));
        jdbc.update("""
                INSERT INTO hospital_public_profiles (hospital_id, tenant_id, listed, online_booking_enabled, online_payment_enabled, payment_required,
                  online_consultation_enabled, show_contacts, show_fees, show_availability, show_images, publish_departments, publish_doctors,
                  publish_services, branch_name, locality, about, facilities, emergency_services, emergency_phone, public_phone, public_email,
                  image_file_ids, cancellation_policy, published_at, published_by, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? THEN NOW() END, CASE WHEN ? THEN ?::uuid END, NOW(), ?)
                ON CONFLICT (hospital_id) DO UPDATE SET listed = EXCLUDED.listed, online_booking_enabled = EXCLUDED.online_booking_enabled,
                  online_payment_enabled = EXCLUDED.online_payment_enabled, payment_required = EXCLUDED.payment_required,
                  online_consultation_enabled = EXCLUDED.online_consultation_enabled, show_contacts = EXCLUDED.show_contacts,
                  show_fees = EXCLUDED.show_fees, show_availability = EXCLUDED.show_availability, show_images = EXCLUDED.show_images,
                  publish_departments = EXCLUDED.publish_departments, publish_doctors = EXCLUDED.publish_doctors,
                  publish_services = EXCLUDED.publish_services, branch_name = EXCLUDED.branch_name, locality = EXCLUDED.locality,
                  about = EXCLUDED.about, facilities = EXCLUDED.facilities, emergency_services = EXCLUDED.emergency_services,
                  emergency_phone = EXCLUDED.emergency_phone, public_phone = EXCLUDED.public_phone, public_email = EXCLUDED.public_email,
                  image_file_ids = EXCLUDED.image_file_ids, cancellation_policy = EXCLUDED.cancellation_policy,
                  published_at = COALESCE(EXCLUDED.published_at, CASE WHEN EXCLUDED.listed THEN hospital_public_profiles.published_at END),
                  published_by = COALESCE(EXCLUDED.published_by, CASE WHEN EXCLUDED.listed THEN hospital_public_profiles.published_by END),
                  updated_at = NOW(), updated_by = EXCLUDED.updated_by, version = hospital_public_profiles.version + 1""",
                hospitalId, h.getTenantId(), listed, booking, payment, required,
                listed && bool(r.onlineConsultationEnabled(), before, "onlineConsultationEnabled"),
                bool(r.showContacts(), before, "showContacts"), bool(r.showFees(), before, "showFees"),
                bool(r.showAvailability(), before, "showAvailability"), bool(r.showImages(), before, "showImages"),
                bool(r.publishDepartments(), before, "publishDepartments"), bool(r.publishDoctors(), before, "publishDoctors"),
                bool(r.publishServices(), before, "publishServices"),
                text(r.branchName(), 150, "Branch name"), text(r.locality(), 150, "Locality"), text(r.about(), 2000, "About"),
                facilitiesText.isEmpty() ? null : facilitiesText, Boolean.TRUE.equals(r.emergencyServices()), emergencyPhone, publicPhone, publicEmail,
                images.isEmpty() ? null : String.join(",", images.stream().map(UUID::toString).toList()),
                text(r.cancellationPolicy(), 600, "Cancellation policy"),
                newlyListed, newlyListed, actor.userId() == null ? null : actor.userId().toString(), actor.userId());
        audit.record(h, actor.userId(), newlyListed ? "PUBLIC_PROFILE_PUBLISHED" : "PUBLIC_PROFILE_UPDATED", "HospitalPublicProfile", hospitalId,
                "Public profile: listed " + listed + ", online booking " + booking + ", online payment " + payment
                        + (required ? " (required)" : ""));
        return profile(actor, hospitalId);
    }

    // ------------------------------------------------------------------------------------------- internal projections

    /** Effective switches for one hospital (used by booking and the public API, also for unlisted hospitals). */
    @Transactional(readOnly = true)
    public Map<String, Object> effective(UUID hospitalId) {
        List<Map<String, Object>> rows = jdbc.query("""
                SELECT h.tenant_id, h.status, NOT h.deleted, COALESCE(o.discovery_enabled, FALSE), COALESCE(o.online_booking_allowed, FALSE),
                       COALESCE(o.online_payment_allowed, FALSE), COALESCE(p.listed, FALSE), COALESCE(p.online_booking_enabled, FALSE),
                       COALESCE(p.online_payment_enabled, FALSE), COALESCE(p.payment_required, FALSE), COALESCE(p.show_fees, TRUE),
                       COALESCE(p.show_availability, TRUE), COALESCE(p.publish_departments, TRUE), COALESCE(p.publish_doctors, TRUE),
                       COALESCE(p.publish_services, TRUE), p.cancellation_policy, COALESCE(p.online_consultation_enabled, FALSE)
                FROM hospitals h
                LEFT JOIN organisation_public_settings o ON o.tenant_id = h.tenant_id
                LEFT JOIN hospital_public_profiles p ON p.hospital_id = h.id
                WHERE h.id = ?""", (rs, i) -> {
            boolean active = "ACTIVE".equals(rs.getString(2)) && rs.getBoolean(3);
            boolean listed = platformDiscovery && active && rs.getBoolean(4) && rs.getBoolean(7);
            boolean booking = listed && rs.getBoolean(5) && rs.getBoolean(8);
            boolean payment = booking && platformPayments && rs.getBoolean(6) && rs.getBoolean(9);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("hospitalId", hospitalId);
            m.put("tenantId", rs.getObject(1, UUID.class));
            m.put("operational", active);
            m.put("listed", listed);
            m.put("onlineBooking", booking);
            m.put("onlinePayment", payment);
            m.put("paymentRequired", payment && rs.getBoolean(10));
            m.put("onlineConsultation", booking && rs.getBoolean(17));
            m.put("showFees", rs.getBoolean(11));
            m.put("showAvailability", rs.getBoolean(12));
            m.put("publishDepartments", listed && rs.getBoolean(13));
            m.put("publishDoctors", listed && rs.getBoolean(14));
            m.put("publishServices", listed && rs.getBoolean(15));
            m.put("cancellationPolicy", rs.getString(16));
            return m;
        }, hospitalId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Hospital not found");
        return rows.get(0);
    }

    /**
     * Every published facility with its public details only. The public API keeps a short-lived snapshot of this list
     * and does matching, distance and ranking itself; nothing here is private (contacts only when published).
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> publishedFacilities() {
        if (!platformDiscovery) return List.of();
        List<Map<String, Object>> rows = jdbc.query("""
                SELECT h.id, h.tenant_id, h.hospital_name, h.hospital_type, h.website, h.timezone, h.logo_file_id,
                       p.branch_name, p.locality, p.about, p.facilities, p.emergency_services, p.emergency_phone, p.public_phone, p.public_email,
                       p.image_file_ids, p.cancellation_policy, p.show_contacts, p.show_fees, p.show_availability, p.show_images,
                       p.publish_departments, p.publish_doctors, p.publish_services, p.online_consultation_enabled,
                       (o.online_booking_allowed AND p.online_booking_enabled) AS booking,
                       (o.online_booking_allowed AND p.online_booking_enabled AND o.online_payment_allowed AND p.online_payment_enabled) AS payment,
                       p.payment_required,
                       a.address_line1, a.address_line2, a.city, a.district, a.state, a.postal_code, a.latitude, a.longitude, a.country
                FROM hospitals h
                JOIN organisation_public_settings o ON o.tenant_id = h.tenant_id AND o.discovery_enabled
                JOIN hospital_public_profiles p ON p.hospital_id = h.id AND p.listed
                LEFT JOIN LATERAL (SELECT * FROM hospital_addresses x WHERE x.hospital_id = h.id AND x.active
                                   ORDER BY x.primary_address DESC, x.created_at LIMIT 1) a ON TRUE
                WHERE h.status = 'ACTIVE' AND NOT h.deleted
                ORDER BY h.hospital_name, h.id""", this::facility);
        if (rows.isEmpty()) return rows;
        // Opening hours, one query for all.
        Map<UUID, List<Map<String, Object>>> hours = new LinkedHashMap<>();
        jdbc.query("""
                SELECT o.hospital_id, o.day_of_week, o.opens_at, o.closes_at, o.open_24_hours, o.closed FROM hospital_operating_hours o
                JOIN hospital_public_profiles p ON p.hospital_id = o.hospital_id AND p.listed""", rs -> {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("day", rs.getString(2));
            d.put("opens", rs.getTime(3) == null ? null : rs.getTime(3).toLocalTime().toString());
            d.put("closes", rs.getTime(4) == null ? null : rs.getTime(4).toLocalTime().toString());
            d.put("open24Hours", rs.getBoolean(5));
            d.put("closed", rs.getBoolean(6));
            hours.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(d);
        });
        for (Map<String, Object> f : rows) f.put("hours", hours.getOrDefault((UUID) f.get("hospitalId"), List.of()));
        return rows;
    }

    private Map<String, Object> facility(ResultSet rs, int i) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean contacts = rs.getBoolean("show_contacts");
        boolean images = rs.getBoolean("show_images");
        boolean booking = rs.getBoolean("booking");
        boolean payment = booking && platformPayments && rs.getBoolean("payment");
        m.put("hospitalId", rs.getObject("id", UUID.class));
        m.put("tenantId", rs.getObject("tenant_id", UUID.class));
        m.put("name", rs.getString("hospital_name"));
        m.put("type", rs.getString("hospital_type"));
        m.put("branchName", rs.getString("branch_name"));
        m.put("locality", rs.getString("locality"));
        m.put("about", rs.getString("about"));
        m.put("facilities", split(rs.getString("facilities")));
        m.put("emergencyServices", rs.getBoolean("emergency_services"));
        m.put("emergencyPhone", rs.getBoolean("emergency_services") ? rs.getString("emergency_phone") : null);
        m.put("phone", contacts ? rs.getString("public_phone") : null);
        m.put("email", contacts ? rs.getString("public_email") : null);
        m.put("website", contacts ? rs.getString("website") : null);
        m.put("timezone", rs.getString("timezone"));
        m.put("logoFileId", images ? rs.getObject("logo_file_id", UUID.class) : null);
        m.put("imageFileIds", images ? split(rs.getString("image_file_ids")) : List.of());
        m.put("cancellationPolicy", rs.getString("cancellation_policy"));
        m.put("showFees", rs.getBoolean("show_fees"));
        m.put("showAvailability", rs.getBoolean("show_availability"));
        m.put("publishDepartments", rs.getBoolean("publish_departments"));
        m.put("publishDoctors", rs.getBoolean("publish_doctors"));
        m.put("publishServices", rs.getBoolean("publish_services"));
        m.put("onlineBooking", booking);
        m.put("onlinePayment", payment);
        m.put("paymentRequired", payment && rs.getBoolean("payment_required"));
        m.put("onlineConsultation", booking && rs.getBoolean("online_consultation_enabled"));
        m.put("addressLine1", rs.getString("address_line1"));
        m.put("addressLine2", rs.getString("address_line2"));
        m.put("city", rs.getString("city"));
        m.put("district", rs.getString("district"));
        m.put("state", rs.getString("state"));
        m.put("postalCode", rs.getString("postal_code"));
        m.put("country", rs.getString("country"));
        m.put("latitude", rs.getObject("latitude"));
        m.put("longitude", rs.getObject("longitude"));
        return m;
    }

    private Map<String, Object> profileRow(UUID hospitalId) {
        List<Map<String, Object>> rows = jdbc.query("SELECT * FROM hospital_public_profiles WHERE hospital_id = ?", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("listed", rs.getBoolean("listed"));
            m.put("onlineBookingEnabled", rs.getBoolean("online_booking_enabled"));
            m.put("onlinePaymentEnabled", rs.getBoolean("online_payment_enabled"));
            m.put("paymentRequired", rs.getBoolean("payment_required"));
            m.put("onlineConsultationEnabled", rs.getBoolean("online_consultation_enabled"));
            m.put("showContacts", rs.getBoolean("show_contacts"));
            m.put("showFees", rs.getBoolean("show_fees"));
            m.put("showAvailability", rs.getBoolean("show_availability"));
            m.put("showImages", rs.getBoolean("show_images"));
            m.put("publishDepartments", rs.getBoolean("publish_departments"));
            m.put("publishDoctors", rs.getBoolean("publish_doctors"));
            m.put("publishServices", rs.getBoolean("publish_services"));
            m.put("branchName", rs.getString("branch_name"));
            m.put("locality", rs.getString("locality"));
            m.put("about", rs.getString("about"));
            m.put("facilities", split(rs.getString("facilities")));
            m.put("emergencyServices", rs.getBoolean("emergency_services"));
            m.put("emergencyPhone", rs.getString("emergency_phone"));
            m.put("publicPhone", rs.getString("public_phone"));
            m.put("publicEmail", rs.getString("public_email"));
            m.put("imageFileIds", split(rs.getString("image_file_ids")));
            m.put("cancellationPolicy", rs.getString("cancellation_policy"));
            m.put("publishedAt", rs.getTimestamp("published_at") == null ? null : rs.getTimestamp("published_at").toInstant().toString());
            m.put("updatedAt", rs.getTimestamp("updated_at").toInstant().toString());
            m.put("version", rs.getLong("version"));
            return m;
        }, hospitalId);
        if (!rows.isEmpty()) return rows.get(0);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("listed", false); d.put("onlineBookingEnabled", false); d.put("onlinePaymentEnabled", false); d.put("paymentRequired", false);
        d.put("onlineConsultationEnabled", false); d.put("showContacts", true); d.put("showFees", true); d.put("showAvailability", true);
        d.put("showImages", true); d.put("publishDepartments", true); d.put("publishDoctors", true); d.put("publishServices", true);
        d.put("facilities", List.of()); d.put("emergencyServices", false); d.put("imageFileIds", List.of()); d.put("version", null);
        return d;
    }

    private static boolean bool(Boolean requested, Map<String, Object> before, String key) {
        return requested != null ? requested : Boolean.TRUE.equals(before.get(key));
    }

    private static String text(String v, int max, String label) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (t.length() > max) throw new InvalidRequestException(label + " can be at most " + max + " characters.");
        return t;
    }

    private static List<String> split(String v) {
        return v == null || v.isBlank() ? List.of() : Arrays.stream(v.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
