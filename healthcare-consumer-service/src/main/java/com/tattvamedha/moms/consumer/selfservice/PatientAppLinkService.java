package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.client.InternalServiceClient;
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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Links a MOMS Patient app account to a hospital patient record.
 *
 * <p>The app user proves they are the patient: UHID and date of birth must match the hospital record, and a one-time
 * code goes to the mobile number the hospital has on file (never to a number typed in the app). A wrong UHID and a
 * wrong date of birth give the same answer, so the endpoint cannot be used to discover who is a patient. Codes are
 * stored as hashes; 5 attempts per code, 5 codes per account per hour, 10-minute expiry.
 */
@Service
public class PatientAppLinkService {

    private static final Logger log = LoggerFactory.getLogger(PatientAppLinkService.class);
    private static final String NOT_VERIFIED = "We could not verify these details. Check the UHID on your hospital card and your date of birth.";

    private final JdbcTemplate jdbc;
    private final InternalServiceClient services;
    private final SecureRandom random = new SecureRandom();

    public PatientAppLinkService(JdbcTemplate jdbc, InternalServiceClient services) {
        this.jdbc = jdbc;
        this.services = services;
    }

    public record LinkChallenge(UUID challengeId, String maskedMobile, Instant expiresAt) {
    }

    public record LinkedPatient(UUID linkId, UUID patientId, UUID tenantId, String uhid, String displayName, String gender,
                                LocalDate dateOfBirth, String relationship, Instant linkedAt) {
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkChallenge request(UUID tenantId, String uhid, LocalDate dateOfBirth) {
        UUID user = currentUser();
        Integer recent = jdbc.queryForObject("""
                SELECT count(*) FROM patient_link_challenges WHERE user_account_id = ? AND created_at > now() - interval '1 hour'""",
                Integer.class, user);
        if (recent != null && recent >= 5) {
            throw new MomsException(HttpStatus.TOO_MANY_REQUESTS, "LINK_RATE_LIMITED",
                    "Too many attempts. Please try again in an hour, or ask the hospital front desk to link your app.");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, mobile, date_of_birth, status FROM patients WHERE tenant_id = ? AND upper(uhid) = upper(?)""",
                tenantId, uhid == null ? "" : uhid.trim());
        Map<String, Object> p = rows.isEmpty() ? null : rows.get(0);
        boolean matches = p != null && dateOfBirth != null && p.get("date_of_birth") != null
                && ((java.sql.Date) p.get("date_of_birth")).toLocalDate().equals(dateOfBirth)
                && "ACTIVE".equals(p.get("status"));
        if (!matches) {
            // Same answer for an unknown UHID and a wrong date of birth: nothing is revealed.
            log.info("Patient link not verified userId={} tenantId={}", user, tenantId);
            // Record the failed try so guessing counts against the hourly limit.
            jdbc.update("""
                    INSERT INTO patient_link_challenges (id, tenant_id, patient_id, user_account_id, otp_hash, attempts, max_attempts, expires_at, created_at)
                    VALUES (?, ?, NULL, ?, 'x', 5, 5, now(), now())""", UUID.randomUUID(), tenantId, user);
            throw new BusinessRuleException("LINK_NOT_VERIFIED", NOT_VERIFIED);
        }
        String mobile = (String) p.get("mobile");
        if (mobile == null || mobile.isBlank()) {
            throw new BusinessRuleException("LINK_NO_MOBILE",
                    "There is no mobile number on your hospital record. Ask the hospital front desk to link your app.");
        }
        UUID patientId = (UUID) p.get("id");
        UUID challengeId = UUID.randomUUID();
        String otp = String.format("%06d", random.nextInt(1_000_000));
        Instant expires = Instant.now().plusSeconds(600);
        jdbc.update("""
                INSERT INTO patient_link_challenges (id, tenant_id, patient_id, user_account_id, otp_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now())""", challengeId, tenantId, patientId, user, hash(challengeId, otp), Timestamp.from(expires));
        sendOtp(tenantId, challengeId, mobile, otp);
        log.info("Patient link code sent challengeId={} userId={} patientId={}", challengeId, user, patientId);
        return new LinkChallenge(challengeId, mask(mobile), expires);
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public LinkedPatient verify(UUID challengeId, String otp) {
        UUID user = currentUser();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT tenant_id, patient_id, otp_hash, attempts, max_attempts, expires_at, verified_at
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
        jdbc.update("""
                INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method,
                    linked_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'SELF', 'ACTIVE', 'MOBILE_OTP', now(), now(), now())
                ON CONFLICT (patient_id, user_account_id) WHERE status = 'ACTIVE' DO NOTHING""",
                UUID.randomUUID(), tenantId, patientId, user);
        log.info("Patient linked to app account patientId={} userId={}", patientId, user);
        return mine().stream().filter(l -> l.patientId().equals(patientId)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<LinkedPatient> mine() {
        return jdbc.query("""
                SELECT l.id, l.patient_id, l.tenant_id, p.uhid, p.first_name, p.last_name, p.gender, p.date_of_birth, l.relationship, l.linked_at
                FROM patient_app_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.user_account_id = ? AND l.status = 'ACTIVE' AND p.status <> 'MERGED' ORDER BY l.linked_at""",
                (rs, i) -> new LinkedPatient(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getString(4), (rs.getString(5) + " " + (rs.getString(6) == null ? "" : rs.getString(6))).trim(),
                        rs.getString(7), rs.getObject(8, LocalDate.class), rs.getString(9), rs.getTimestamp(10).toInstant()),
                currentUser());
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
        return jdbc.query("""
                SELECT l.patient_id, l.tenant_id FROM patient_app_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.user_account_id = ? AND l.status = 'ACTIVE' AND p.status <> 'MERGED'""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("patientId", rs.getObject(1, UUID.class));
                    m.put("tenantId", rs.getObject(2, UUID.class));
                    return m;
                }, userId);
    }

    private void sendOtp(UUID tenantId, UUID challengeId, String mobile, String otp) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("idempotencyKey", "patient-link-" + challengeId);
        request.put("tenantId", tenantId);
        request.put("type", "PATIENT_LINK_OTP");
        request.put("priority", "HIGH");
        request.put("bypassPreferences", false);
        request.put("commonVariables", Map.of("otp", otp, "expiresInMinutes", 10));
        request.put("recipients", List.of(Map.of("channel", "SMS", "destination", mobile)));
        // Sent synchronously (not through the outbox) so the code is never stored in plain text here.
        services.post("notification-service", "/api/notifications/v1/notifications", tenantId, null,
                "patient-link-" + challengeId, request, new ParameterizedTypeReference<Map<String, Object>>() { });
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

    static String mask(String mobile) {
        String m = mobile.trim();
        return m.length() <= 4 ? "****" : "*".repeat(m.length() - 4) + m.substring(m.length() - 4);
    }
}
