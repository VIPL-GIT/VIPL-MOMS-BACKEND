package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Links a Swastya (patient app) account to a hospital patient record. Two ways, both ending in a one-time code sent to
 * the contacts on the hospital record (never to a number typed in the app):
 * <ul>
 *   <li><b>Found by my mobile/email</b>: records whose mobile or email is one the app account has verified are listed
 *       (organisation, masked name, UHID ending), in every organisation. The patient confirms one with their date of
 *       birth (birth year when the hospital recorded an estimated age).</li>
 *   <li><b>UHID</b>: organisation + UHID + date of birth, for records with other contacts.</li>
 * </ul>
 * A wrong UHID and a wrong date of birth give the same answer, so neither path can be used to discover who is a
 * patient. Codes are stored as hashes; 5 attempts per code, 5 tries per account per hour, 10-minute expiry. Every link
 * is audited and the record's own mobile/email is told that the record was linked.
 */
@Service
public class PatientAppLinkService {

    private static final Logger log = LoggerFactory.getLogger(PatientAppLinkService.class);
    private static final String NOT_VERIFIED = "We could not verify these details. Check the UHID on your hospital card and your date of birth.";
    private static final String DOB_NOT_VERIFIED = "The date of birth does not match this hospital record. Check it, or ask the hospital front desk to link your app.";

    private final JdbcTemplate jdbc;
    private final PatientLinkNotices notices;
    private final AuditPublisher audit;
    private final SecureRandom random = new SecureRandom();
    private com.tattvamedha.moms.common.entitlement.EntitlementService entitlements;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEntitlements(com.tattvamedha.moms.common.entitlement.EntitlementService entitlements) {
        this.entitlements = entitlements;
    }

    /**
     * Whether the organisation's subscription includes this patient channel (WEB: patient web portal, APP: Swastya app).
     * An organisation without a subscription, or when licensing cannot be reached, is not filtered.
     */
    boolean channelAllowed(UUID tenantId, String channel) {
        if (entitlements == null || tenantId == null) return true;
        return entitlements.get(tenantId).has("WEB".equals(channel) ? "PATIENT_WEB_PORTAL" : "PATIENT_MOBILE_APP");
    }

    public PatientAppLinkService(JdbcTemplate jdbc, PatientLinkNotices notices, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.notices = notices;
        this.audit = audit;
    }

    /** {@code maskedMobile} is kept for older app builds: the first place the code went. */
    public record LinkChallenge(UUID challengeId, String maskedMobile, List<String> sentTo, Instant expiresAt) {
    }

    public record LinkedPatient(UUID linkId, UUID patientId, UUID tenantId, String organisationName, String uhid, String displayName,
                                String gender, LocalDate dateOfBirth, String relationship, String linkedBy, Instant linkedAt) {
    }

    /**
     * A hospital record that uses one of my verified contacts. {@code confirmWith}: DATE_OF_BIRTH, BIRTH_YEAR (the
     * hospital recorded an estimated age) or FRONT_DESK (no date of birth on the record).
     */
    public record FoundRecord(UUID patientId, UUID tenantId, String organisationName, String maskedName, String uhidEnding,
                              String matchedBy, String confirmWith) {
    }

    @Transactional(readOnly = true)
    public List<FoundRecord> foundByMyContacts() {
        UUID user = currentUser();
        PatientLinkNotices.AppContacts contacts = notices.verifiedContacts(user);
        if (contacts.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id, p.tenant_id, p.first_name, p.last_name, p.uhid, p.date_of_birth, p.date_of_birth_estimated,
                       (p.mobile = ?) AS by_mobile, (lower(p.email) = ?) AS by_email
                FROM patients p
                WHERE p.status = 'ACTIVE' AND (p.mobile = ? OR lower(p.email) = ?)
                  AND NOT EXISTS (SELECT 1 FROM patient_app_links l
                                  WHERE l.patient_id = p.id AND l.user_account_id = ? AND l.status = 'ACTIVE')
                ORDER BY p.created_at LIMIT 20""",
                contacts.mobile(), contacts.email(), contacts.mobile(), contacts.email(), user);
        Map<UUID, String> orgs = notices.organisationNames(rows.stream().map(r -> (UUID) r.get("tenant_id")).distinct().toList());
        return rows.stream().map(r -> new FoundRecord((UUID) r.get("id"), (UUID) r.get("tenant_id"), orgs.get((UUID) r.get("tenant_id")),
                PatientLinkNotices.maskName((String) r.get("first_name"), (String) r.get("last_name")),
                ending((String) r.get("uhid")),
                Boolean.TRUE.equals(r.get("by_mobile")) ? "MOBILE" : "EMAIL",
                r.get("date_of_birth") == null ? "FRONT_DESK" : Boolean.TRUE.equals(r.get("date_of_birth_estimated")) ? "BIRTH_YEAR" : "DATE_OF_BIRTH"))
                .toList();
    }

    /** Confirm a record found by my contacts: date of birth (or birth year), then a code to the matching contact. */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkChallenge confirmFound(UUID patientId, LocalDate dateOfBirth, Integer birthYear) {
        return confirmFound(patientId, dateOfBirth, birthYear, "SELF");
    }

    /** As above; {@code relationship} SELF (my own record) or GUARDIAN (a family member I look after). */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkChallenge confirmFound(UUID patientId, LocalDate dateOfBirth, Integer birthYear, String relationship) {
        String rel = relationship(relationship);
        UUID user = currentUser();
        enforceHourlyLimit(user);
        PatientLinkNotices.AppContacts contacts = notices.verifiedContacts(user);
        List<Map<String, Object>> rows = contacts.isEmpty() ? List.of() : jdbc.queryForList("""
                SELECT id, tenant_id, uhid, mobile, email, date_of_birth, date_of_birth_estimated FROM patients
                WHERE id = ? AND status = 'ACTIVE' AND (mobile = ? OR lower(email) = ?)""",
                patientId, contacts.mobile(), contacts.email());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("LINK_RECORD_NOT_FOUND",
                    "This record no longer matches your verified mobile number or email. Refresh the list, or link with your UHID.");
        }
        Map<String, Object> p = rows.get(0);
        UUID tenantId = (UUID) p.get("tenant_id");
        if (!birthMatches(p, dateOfBirth, birthYear)) {
            recordFailedTry(tenantId, user);
            log.info("Found-record link not verified userId={} patientId={}", user, patientId);
            throw new BusinessRuleException("LINK_NOT_VERIFIED", DOB_NOT_VERIFIED);
        }
        // The code goes only to the contact(s) the app account has verified and the record also has.
        List<PatientLinkNotices.Destination> to = new java.util.ArrayList<>();
        if (contacts.mobile() != null && contacts.mobile().equals(p.get("mobile"))) to.add(new PatientLinkNotices.Destination("SMS", contacts.mobile()));
        if (contacts.email() != null && p.get("email") != null && contacts.email().equalsIgnoreCase(((String) p.get("email")).trim())) {
            to.add(new PatientLinkNotices.Destination("EMAIL", ((String) p.get("email")).trim()));
        }
        ensureSelfFree(patientId, user, rel);
        return issueCode(tenantId, patientId, user, to, rel);
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkChallenge request(UUID tenantId, String uhid, LocalDate dateOfBirth) {
        return request(tenantId, uhid, dateOfBirth, "SELF");
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkChallenge request(UUID tenantId, String uhid, LocalDate dateOfBirth, String relationship) {
        String rel = relationship(relationship);
        UUID user = currentUser();
        enforceHourlyLimit(user);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, mobile, email, date_of_birth, date_of_birth_estimated, status FROM patients WHERE tenant_id = ? AND upper(uhid) = upper(?)""",
                tenantId, uhid == null ? "" : uhid.trim());
        Map<String, Object> p = rows.isEmpty() ? null : rows.get(0);
        boolean matches = p != null && "ACTIVE".equals(p.get("status")) && birthMatches(p, dateOfBirth, null);
        if (!matches) {
            // Same answer for an unknown UHID and a wrong date of birth: nothing is revealed.
            log.info("Patient link not verified userId={} tenantId={}", user, tenantId);
            recordFailedTry(tenantId, user);
            throw new BusinessRuleException("LINK_NOT_VERIFIED", NOT_VERIFIED);
        }
        List<PatientLinkNotices.Destination> to = PatientLinkNotices.destinations((String) p.get("mobile"), (String) p.get("email"));
        if (to.isEmpty()) {
            throw new BusinessRuleException("LINK_NO_CONTACT",
                    "Your hospital record has no mobile number or email to send a code to. Ask the hospital front desk to link your app: "
                            + "they can do it from your patient record.");
        }
        ensureSelfFree((UUID) p.get("id"), user, rel);
        return issueCode(tenantId, (UUID) p.get("id"), user, to, rel);
    }

    private void enforceHourlyLimit(UUID user) {
        Integer recent = jdbc.queryForObject("""
                SELECT count(*) FROM patient_link_challenges WHERE user_account_id = ? AND created_at > now() - interval '1 hour'""",
                Integer.class, user);
        if (recent != null && recent >= 5) {
            throw new MomsException(HttpStatus.TOO_MANY_REQUESTS, "LINK_RATE_LIMITED",
                    "Too many tries in the last hour. Try again later, or ask the hospital front desk to link your app from your patient record.");
        }
    }

    /** Records a failed try so guessing counts against the hourly limit. */
    private void recordFailedTry(UUID tenantId, UUID user) {
        jdbc.update("""
                INSERT INTO patient_link_challenges (id, tenant_id, patient_id, user_account_id, otp_hash, attempts, max_attempts, expires_at, created_at)
                VALUES (?, ?, NULL, ?, 'x', 5, 5, now(), now())""", UUID.randomUUID(), tenantId, user);
    }

    /** Exact date of birth; for an estimated age, the year (from the date given, or the birth year given) is enough. */
    static boolean birthMatches(Map<String, Object> p, LocalDate dateOfBirth, Integer birthYear) {
        Object recorded = p.get("date_of_birth");
        if (recorded == null) return false;
        LocalDate dob = recorded instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) recorded;
        if (Boolean.TRUE.equals(p.get("date_of_birth_estimated"))) {
            Integer year = birthYear != null ? birthYear : dateOfBirth == null ? null : dateOfBirth.getYear();
            return year != null && year == dob.getYear();
        }
        return dob.equals(dateOfBirth);
    }

    static String relationship(String r) {
        if (r == null || r.isBlank() || "SELF".equalsIgnoreCase(r.trim())) return "SELF";
        if ("GUARDIAN".equalsIgnoreCase(r.trim()) || "FAMILY".equalsIgnoreCase(r.trim())) return "GUARDIAN";
        throw new BusinessRuleException("RELATIONSHIP_INVALID", "Choose whether this is your own record or a family member's.");
    }

    /** A record has one "own record" link: someone else's own account already holding it must be told apart. */
    private void ensureSelfFree(UUID patientId, UUID user, String rel) {
        if (!"SELF".equals(rel)) return;
        Integer taken = jdbc.queryForObject("""
                SELECT count(*) FROM patient_app_links WHERE patient_id = ? AND status = 'ACTIVE' AND relationship = 'SELF'
                  AND user_account_id <> ?""", Integer.class, patientId, user);
        if (taken != null && taken > 0) {
            throw new BusinessRuleException("LINK_SELF_TAKEN",
                    "This record is already linked to the patient's own app account. If you look after this patient, link it as a family member.");
        }
    }

    private LinkChallenge issueCode(UUID tenantId, UUID patientId, UUID user, List<PatientLinkNotices.Destination> to, String rel) {
        UUID challengeId = UUID.randomUUID();
        String otp = String.format("%06d", random.nextInt(1_000_000));
        Instant expires = Instant.now().plusSeconds(600);
        jdbc.update("""
                INSERT INTO patient_link_challenges (id, tenant_id, patient_id, user_account_id, otp_hash, expires_at, created_at, relationship)
                VALUES (?, ?, ?, ?, ?, ?, now(), ?)""", challengeId, tenantId, patientId, user, hash(challengeId, otp), Timestamp.from(expires), rel);
        notices.sendCode(tenantId, challengeId, to, otp, notices.organisationName(tenantId));
        List<String> sentTo = to.stream().map(PatientLinkNotices.Destination::masked).toList();
        log.info("Patient link code sent challengeId={} userId={} patientId={} channels={}", challengeId, user, patientId,
                to.stream().map(PatientLinkNotices.Destination::channel).toList());
        return new LinkChallenge(challengeId, sentTo.get(0), sentTo, expires);
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkedPatient verify(UUID challengeId, String otp) {
        UUID user = currentUser();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT tenant_id, patient_id, otp_hash, attempts, max_attempts, expires_at, verified_at, relationship
                FROM patient_link_challenges WHERE id = ? AND user_account_id = ? FOR UPDATE""", challengeId, user);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("LINK_CHALLENGE_NOT_FOUND", "This code request was not found. Request a new code.");
        }
        Map<String, Object> c = rows.get(0);
        if (c.get("patient_id") == null || c.get("verified_at") != null || ((Timestamp) c.get("expires_at")).toInstant().isBefore(Instant.now())
                || (Integer) c.get("attempts") >= (Integer) c.get("max_attempts")) {
            throw new BusinessRuleException("LINK_CODE_EXPIRED", "This code has expired or was used. Request a new code.");
        }
        jdbc.update("UPDATE patient_link_challenges SET attempts = attempts + 1 WHERE id = ?", challengeId);
        boolean ok = otp != null && MessageDigest.isEqual(hash(challengeId, otp.trim()).getBytes(StandardCharsets.UTF_8),
                ((String) c.get("otp_hash")).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            int left = (Integer) c.get("max_attempts") - (Integer) c.get("attempts") - 1;
            throw new BusinessRuleException("LINK_CODE_WRONG", left > 0
                    ? "The code is not correct. " + left + (left == 1 ? " attempt" : " attempts") + " left."
                    : "The code is not correct. Request a new code.");
        }
        jdbc.update("UPDATE patient_link_challenges SET verified_at = now() WHERE id = ?", challengeId);
        UUID patientId = (UUID) c.get("patient_id");
        UUID tenantId = (UUID) c.get("tenant_id");
        String rel = c.get("relationship") == null ? "SELF" : (String) c.get("relationship");
        ensureSelfFree(patientId, user, rel);
        createLink(jdbc, audit, notices, tenantId, patientId, user, "MOBILE_OTP", rel,
                "SELF".equals(rel) ? "by the patient in the app" : "by a family member or guardian in the app");
        log.info("Patient linked to app account patientId={} userId={}", patientId, user);
        return mine().stream().filter(l -> l.patientId().equals(patientId)).findFirst().orElseThrow();
    }

    /**
     * Creates the active link (idempotent), audits it and, after commit, tells the record's own mobile/email. Shared
     * with the front desk path. Returns the link id, or null when this account was already linked.
     */
    static UUID createLink(JdbcTemplate jdbc, AuditPublisher audit, PatientLinkNotices notices, UUID tenantId, UUID patientId,
                           UUID user, String method, String relationship, String linkedBy) {
        UUID linkId = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method,
                    linked_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?, now(), now(), now())
                ON CONFLICT (patient_id, user_account_id) WHERE status = 'ACTIVE' DO NOTHING""",
                linkId, tenantId, patientId, user, relationship, method);
        if (inserted == 0) {
            return null;
        }
        audit.record(tenantId, null, AuditPublisher.AuditCategory.DATA_CHANGE, "PATIENT_APP_LINKED", "Patient", patientId, patientId,
                "Patient record linked to a Swastya app account as " + ("SELF".equals(relationship) ? "the patient" : "family member/guardian")
                        + " (" + ("FRONT_DESK".equals(method) ? "front desk" : "ONLINE_REGISTRATION".equals(method)
                        ? "record created by this account when booking online" : "code sent to the record's contacts") + ")");
        Map<String, Object> p = jdbc.queryForMap("SELECT uhid, mobile, email FROM patients WHERE id = ?", patientId);
        notices.linkedNoticeAfterCommit(tenantId, linkId, PatientLinkNotices.destinations((String) p.get("mobile"), (String) p.get("email")),
                notices.organisationName(tenantId), (String) p.get("uhid"), linkedBy);
        return linkId;
    }

    private static String ending(String uhid) {
        return uhid == null || uhid.length() <= 4 ? uhid : uhid.substring(uhid.length() - 4);
    }

    @Transactional(readOnly = true)
    public List<LinkedPatient> mine() {
        List<LinkedPatient> raw = jdbc.query("""
                SELECT l.id, l.patient_id, l.tenant_id, p.uhid, p.first_name, p.last_name, p.gender, p.date_of_birth, l.relationship,
                       l.verification_method, l.linked_at
                FROM patient_app_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.user_account_id = ? AND l.status = 'ACTIVE' AND p.status <> 'MERGED' ORDER BY l.linked_at""",
                (rs, i) -> new LinkedPatient(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), null,
                        rs.getString(4), (rs.getString(5) + " " + (rs.getString(6) == null ? "" : rs.getString(6))).trim(),
                        rs.getString(7), rs.getObject(8, LocalDate.class), rs.getString(9),
                        "FRONT_DESK".equals(rs.getString(10)) ? "FRONT_DESK" : "PATIENT", rs.getTimestamp(11).toInstant()),
                currentUser());
        String channel = com.tattvamedha.moms.common.selfservice.PatientSelfAccess.channel();
        raw = raw.stream().filter(l -> channelAllowed(l.tenantId(), channel)).toList();
        if (raw.isEmpty()) return raw;
        Map<UUID, String> orgs = notices.organisationNames(raw.stream().map(LinkedPatient::tenantId).distinct().toList());
        return raw.stream().map(l -> new LinkedPatient(l.linkId(), l.patientId(), l.tenantId(), orgs.get(l.tenantId()), l.uhid(),
                l.displayName(), l.gender(), l.dateOfBirth(), l.relationship(), l.linkedBy(), l.linkedAt())).toList();
    }

    @Transactional
    public void unlink(UUID patientId) {
        int n = jdbc.update("""
                UPDATE patient_app_links SET status = 'REVOKED', revoked_at = now(), revoked_reason = 'USER_UNLINKED', updated_at = now()
                WHERE patient_id = ? AND user_account_id = ? AND status = 'ACTIVE'""", patientId, currentUser());
        if (n == 0) {
            throw new ResourceNotFoundException("LINK_NOT_FOUND", "This patient is not linked to your app.");
        }
        log.info("Patient unlinked from app account patientId={} userId={}", patientId, currentUser());
    }

    /** notification-service: which app accounts receive a patient's push/in-app notifications. */
    @Transactional(readOnly = true)
    public List<UUID> appAccounts(UUID patientId) {
        return jdbc.queryForList("SELECT user_account_id FROM patient_app_links WHERE patient_id = ? AND status = 'ACTIVE'",
                UUID.class, patientId);
    }

    /** Other services: which patients (and organisations) an app account may see. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> patientsOf(UUID userId) {
        return patientsOf(userId, null);
    }

    /** As above, without organisations whose subscription does not include the patient's channel (WEB or APP). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> patientsOf(UUID userId, String channel) {
        return jdbc.query("""
                SELECT l.patient_id, l.tenant_id FROM patient_app_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.user_account_id = ? AND l.status = 'ACTIVE' AND p.status <> 'MERGED'""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("patientId", rs.getObject(1, UUID.class));
                    m.put("tenantId", rs.getObject(2, UUID.class));
                    return m;
                }, userId).stream().filter(m -> channel == null || channelAllowed((UUID) m.get("tenantId"), channel)).toList();
    }

    private static UUID currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        try {
            return UUID.fromString(auth.getName());
        } catch (RuntimeException e) {
            throw new MomsException(HttpStatus.FORBIDDEN, "APP_ACCOUNT_REQUIRED", "Sign in to the MOMS Patient app first.");
        }
    }

    private static String hash(UUID challengeId, String otp) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((challengeId + ":" + otp).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

}
