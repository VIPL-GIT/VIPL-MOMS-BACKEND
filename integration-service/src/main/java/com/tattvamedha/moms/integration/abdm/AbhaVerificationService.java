package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway.AbdmUnavailableException;
import com.tattvamedha.moms.integration.service.SecretCipher;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * ABHA verification: an authenticated check with ABDM (OTP to the mobile registered with the ABHA, or to the
 * Aadhaar-linked mobile), never a directory lookup. The OTP is forwarded to the gateway in the same request and
 * never stored. The verified profile is kept encrypted for a short time, until healthcare-consumer-service reviews
 * it against the patient record and links it (or it expires and is erased).
 */
@Service
public class AbhaVerificationService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(AbhaVerificationService.class);
    static final int MAX_ATTEMPTS = 3;
    static final long VERIFIED_MINUTES = 30;
    private static final Set<String> OTP_METHODS = Set.of("ABHA_MOBILE_OTP", "ABHA_AADHAAR_OTP");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final AbdmSettingsService settings;
    private final SecretCipher cipher;
    private final AbdmActivityLog activity;
    private final AuditPublisher audit;
    private final ReferenceDataClient references;

    public AbhaVerificationService(JdbcTemplate jdbc, AbdmSettingsService settings, SecretCipher cipher, AbdmActivityLog activity,
                                   AuditPublisher audit, ReferenceDataClient references) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.cipher = cipher;
        this.activity = activity;
        this.audit = audit;
        this.references = references;
    }

    public record StartResult(UUID verificationId, String method, String identifierMasked, String destinationMasked,
                              Instant expiresAt, String environment, boolean simulated, String hint) {
    }

    /** Shown to staff for review: masked identifiers and the demographics ABDM shared. */
    public record ProfileView(String abhaNumberMasked, String abhaAddressMasked, String fullName, String gender, Integer yearOfBirth) {
    }

    public record ConfirmResult(UUID verificationId, String status, int attemptsLeft, String failureReason, ProfileView profile,
                                String environment, boolean simulated) {
    }

    /** Full result for healthcare-consumer-service (internal call only). */
    public record InternalVerification(UUID id, UUID tenantId, UUID hospitalId, UUID patientId, String status, String method,
                                       String environment, boolean simulated, String abhaNumber, String abhaAddress,
                                       String fullName, String gender, Integer yearOfBirth, String failureReason, Instant verifiedAt) {
    }

    record Profile(String abhaNumber, String abhaAddress, String fullName, String gender, Integer yearOfBirth, String mobileMasked) {
    }

    // ------------------------------------------------------------------------------------------------ OTP flow

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public StartResult start(UUID tenantId, UUID hospitalId, UUID patientId, String method, String identifier, boolean patientApp) {
        if (!OTP_METHODS.contains(method)) {
            throw new BusinessRuleException("INVALID_METHOD", "Choose how the patient will receive the code.");
        }
        String id = AbhaFormat.normalise(identifier);
        if ("ABHA_AADHAAR_OTP".equals(method) && !id.matches("\\d{14}")) {
            throw new BusinessRuleException("ABHA_NUMBER_REQUIRED", "Aadhaar OTP verification needs the 14-digit ABHA number.");
        }
        UUID actor = ActorResolver.currentUserIdOrNull();
        Integer recent = jdbc.queryForObject("""
                SELECT count(*) FROM abdm_verifications WHERE tenant_id = ? AND initiated_by IS NOT DISTINCT FROM ?
                AND created_at > now() - interval '10 minutes' AND method IN ('ABHA_MOBILE_OTP', 'ABHA_AADHAAR_OTP')""", Integer.class,
                tenantId, actor);
        if (recent != null && recent >= 10) {
            throw new BusinessRuleException("TOO_MANY_VERIFICATIONS", "Too many verification attempts. Wait a few minutes and try again.");
        }
        AbdmSettingsService.Active active = settings.require(tenantId, hospitalId, "VERIFY");
        AbdmGateway.OtpChallenge challenge;
        try {
            challenge = active.gateway().requestOtp(method, id);
        } catch (AbdmUnavailableException e) {
            activity.record(tenantId, hospitalId, patientId, "ABHA_OTP_REQUEST", "FAILED", active.environment(), e.getMessage());
            throw new BusinessRuleException(e.code(), e.getMessage());
        }
        UUID vid = UUID.randomUUID();
        Instant expires = challenge.expiresAt() == null ? Instant.now().plus(10, ChronoUnit.MINUTES) : challenge.expiresAt();
        jdbc.update("""
                INSERT INTO abdm_verifications (id, tenant_id, hospital_id, patient_id, method, environment, identifier_masked,
                  destination_masked, gateway_txn_cipher, status, attempts, expires_at, initiated_by, initiated_by_patient_app,
                  created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OTP_SENT', 0, ?, ?, ?, now(), now(), 0)""",
                vid, tenantId, hospitalId, patientId, method, active.environment(), AbhaFormat.mask(id), challenge.destinationMasked(),
                cipher.encrypt(challenge.transactionRef()), Timestamp.from(expires), actor, patientApp);
        activity.record(tenantId, hospitalId, patientId, "ABHA_OTP_REQUEST", "OK", active.environment(),
                "Code sent for " + AbhaFormat.mask(id) + (active.simulated() ? " (mock)" : ""));
        log.info("ABHA verification started verificationId={} method={} environment={}", vid, method, active.environment());
        return new StartResult(vid, method, AbhaFormat.mask(id), challenge.destinationMasked(), expires, active.environment(),
                active.simulated(), active.simulated() ? challenge.hint() : null);
    }

    @Transactional
    public ConfirmResult confirm(UUID tenantId, UUID hospitalId, UUID patientIdOrNull, UUID verificationId, String otp, boolean patientApp) {
        if (otp == null || !otp.matches("\\d{4,8}")) {
            throw new BusinessRuleException("INVALID_OTP", "Enter the code the patient received.");
        }
        Map<String, Object> row = jdbc.query("""
                SELECT tenant_id, hospital_id, patient_id, method, environment, gateway_txn_cipher, status, attempts, expires_at
                FROM abdm_verifications WHERE id = ? FOR UPDATE""", rs -> {
            if (!rs.next()) {
                return null;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tenant", rs.getObject(1, UUID.class));
            m.put("hospital", rs.getObject(2, UUID.class));
            m.put("patient", rs.getObject(3, UUID.class));
            m.put("method", rs.getString(4));
            m.put("environment", rs.getString(5));
            m.put("txn", rs.getString(6));
            m.put("status", rs.getString(7));
            m.put("attempts", rs.getInt(8));
            m.put("expires", rs.getTimestamp(9).toInstant());
            return m;
        }, verificationId);
        if (row == null || !tenantId.equals(row.get("tenant"))
                || (!patientApp && hospitalId != null && !hospitalId.equals(row.get("hospital")))
                || (patientApp && (patientIdOrNull == null || !patientIdOrNull.equals(row.get("patient"))))) {
            throw new ResourceNotFoundException("VERIFICATION_NOT_FOUND", "This verification was not found. Start again.");
        }
        String environment = (String) row.get("environment");
        boolean simulated = "MOCK".equals(environment);
        if (!"OTP_SENT".equals(row.get("status"))) {
            throw new BusinessRuleException("VERIFICATION_CLOSED", "This verification is already finished. Start a new one if needed.");
        }
        if (((Instant) row.get("expires")).isBefore(Instant.now())) {
            close(verificationId, "EXPIRED", "The code expired.");
            return new ConfirmResult(verificationId, "EXPIRED", 0, "The code expired. Start again.", null, environment, simulated);
        }
        AbdmGateway gateway = settings.require(tenantId, (UUID) row.get("hospital") == null ? hospitalId : (UUID) row.get("hospital"), "VERIFY").gateway();
        if (!gateway.environment().equals(environment)) {
            close(verificationId, "FAILED", "The hospital's ABDM environment changed during verification.");
            throw new BusinessRuleException("ENVIRONMENT_CHANGED", "The ABDM environment changed. Start the verification again.");
        }
        AbdmGateway.VerifiedProfile p;
        try {
            p = gateway.verifyOtp((String) row.get("method"), cipher.decrypt((String) row.get("txn")), otp);
        } catch (AbdmUnavailableException e) {
            throw new BusinessRuleException(e.code(), e.getMessage());
        }
        int attempts = (Integer) row.get("attempts") + 1;
        UUID patient = (UUID) row.get("patient");
        UUID hospital = (UUID) row.get("hospital");
        if (p.verified()) {
            Profile profile = new Profile(p.abhaNumber(), p.abhaAddress(), p.fullName(), p.gender(), p.yearOfBirth(), p.mobileMasked());
            jdbc.update("""
                    UPDATE abdm_verifications SET status = 'VERIFIED', attempts = ?, profile_cipher = ?, verified_at = now(),
                      expires_at = now() + make_interval(mins => ?), gateway_txn_cipher = NULL, updated_at = now(), version = version + 1
                    WHERE id = ?""", attempts, cipher.encrypt(JSON.writeValueAsString(profile)), (int) VERIFIED_MINUTES, verificationId);
            activity.record(tenantId, hospital, patient, "ABHA_VERIFIED", "OK", environment, simulated ? "Mock verification" : null);
            audit.record(tenantId, hospital, AuditCategory.SECURITY, "ABHA_VERIFIED_WITH_ABDM", "AbdmVerification", verificationId, patient,
                    "ABHA verified" + (simulated ? " in the simulator (mock)" : " with ABDM " + environment.toLowerCase(Locale.ROOT)));
            return new ConfirmResult(verificationId, "VERIFIED", 0, null, view(profile), environment, simulated);
        }
        boolean closed = !p.retryable() || attempts >= MAX_ATTEMPTS;
        jdbc.update("UPDATE abdm_verifications SET attempts = ?, status = ?, failure_reason = ?, updated_at = now(), version = version + 1 WHERE id = ?",
                attempts, closed ? "FAILED" : "OTP_SENT", p.failureReason(), verificationId);
        activity.record(tenantId, hospital, patient, "ABHA_VERIFICATION", closed ? "FAILED" : "RETRY", environment, p.failureReason());
        return new ConfirmResult(verificationId, closed ? "FAILED" : "OTP_SENT", closed ? 0 : MAX_ATTEMPTS - attempts,
                closed ? p.failureReason() + " Verification failed; start again." : p.failureReason(), null, environment, simulated);
    }

    // ------------------------------------------------------------------------------------------------ other sources

    /** A profile ABDM pushed to the facility (Scan & Share). Already authenticated by the patient in their ABHA app. */
    UUID recordSharedProfile(UUID tenantId, UUID hospitalId, String environment, Profile profile) {
        UUID vid = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO abdm_verifications (id, tenant_id, hospital_id, method, environment, identifier_masked, status, attempts,
                  profile_cipher, expires_at, verified_at, created_at, updated_at, version)
                VALUES (?, ?, ?, 'SCAN_SHARE', ?, ?, 'VERIFIED', 0, ?, now() + interval '1 day', now(), now(), now(), 0)""",
                vid, tenantId, hospitalId, environment, AbhaFormat.mask(profile.abhaAddress() != null ? profile.abhaAddress() : profile.abhaNumber()),
                cipher.encrypt(JSON.writeValueAsString(profile)));
        return vid;
    }

    /**
     * Mock only: a synthetic ABHA made from the patient's demographics, to rehearse "Create ABHA". Real creation is
     * Aadhaar- or driving-licence-based enrolment with ABDM and is not available here; MOMS never takes Aadhaar numbers.
     */
    @Transactional
    public ConfirmResult mockCreate(Scope scope, UUID patientId) {
        AbdmSettingsService.Active active = settings.require(scope.tenantId(), scope.hospitalId(), "CREATE");
        if (!active.simulated()) {
            throw new BusinessRuleException("ABHA_CREATION_NOT_AVAILABLE", "Creating an ABHA needs Aadhaar-based enrolment with ABDM, "
                    + "which is not built. Ask the patient to create one in the ABHA app or at abha.abdm.gov.in, then verify it here.");
        }
        ReferenceDataClient.PatientRef p = references.activePatient(scope, patientId);
        String digits = "009" + String.format("%011d", ThreadLocalRandom.current().nextLong(1L, 99_999_999_999L));
        String first = p.fullName().trim().split("\\s+")[0].toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String address = (first.length() < 3 ? "patient" : first) + "." + digits.substring(9) + "@mock";
        String gender = p.gender() == null ? null : switch (p.gender()) {
            case "MALE" -> "M";
            case "FEMALE" -> "F";
            case "OTHER" -> "O";
            default -> null;
        };
        Profile profile = new Profile(digits, address, p.fullName(), gender, p.dateOfBirth() == null ? null : p.dateOfBirth().getYear(), null);
        UUID vid = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO abdm_verifications (id, tenant_id, hospital_id, patient_id, method, environment, identifier_masked, status,
                  attempts, profile_cipher, expires_at, verified_at, initiated_by, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, 'MOCK_CREATE', 'MOCK', ?, 'VERIFIED', 0, ?, now() + make_interval(mins => ?), now(), ?, now(), now(), 0)""",
                vid, scope.tenantId(), scope.hospitalId(), patientId, AbhaFormat.mask(digits), cipher.encrypt(JSON.writeValueAsString(profile)),
                (int) VERIFIED_MINUTES, ActorResolver.currentUserIdOrNull());
        activity.record(scope.tenantId(), scope.hospitalId(), patientId, "ABHA_CREATE_MOCK", "OK", "MOCK", "Synthetic ABHA created in the simulator");
        return new ConfirmResult(vid, "VERIFIED", 0, null, view(profile), "MOCK", true);
    }

    // ------------------------------------------------------------------------------------------------ internal

    @Transactional
    public InternalVerification internal(UUID tenantId, UUID verificationId) {
        var v = jdbc.query("""
                SELECT tenant_id, hospital_id, patient_id, status, method, environment, profile_cipher, failure_reason, verified_at, expires_at
                FROM abdm_verifications WHERE id = ?""", rs -> {
            if (!rs.next() || !tenantId.equals(rs.getObject(1, UUID.class))) {
                return null;
            }
            String status = rs.getString(4);
            boolean expired = ("VERIFIED".equals(status) || "OTP_SENT".equals(status)) && rs.getTimestamp(10).toInstant().isBefore(Instant.now());
            Profile p = null;
            if ("VERIFIED".equals(status) && !expired && rs.getString(7) != null) {
                p = JSON.readValue(cipher.decrypt(rs.getString(7)), Profile.class);
            }
            Timestamp verifiedAt = rs.getTimestamp(9);
            return new InternalVerification(verificationId, tenantId, rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                    expired ? "EXPIRED" : status, rs.getString(5), rs.getString(6), "MOCK".equals(rs.getString(6)),
                    p == null ? null : p.abhaNumber(), p == null ? null : p.abhaAddress(), p == null ? null : p.fullName(),
                    p == null ? null : p.gender(), p == null ? null : p.yearOfBirth(),
                    expired ? "The verification expired. Verify again." : rs.getString(8), verifiedAt == null ? null : verifiedAt.toInstant());
        }, verificationId);
        if (v == null) {
            throw new ResourceNotFoundException("VERIFICATION_NOT_FOUND", "Verification not found.");
        }
        if ("EXPIRED".equals(v.status())) {
            close(verificationId, "EXPIRED", null);
        }
        return v;
    }

    @Transactional
    public void consume(UUID tenantId, UUID verificationId, UUID patientId) {
        int n = jdbc.update("""
                UPDATE abdm_verifications SET status = 'CONSUMED', consumed_at = now(), consumed_patient_id = ?, profile_cipher = NULL,
                  updated_at = now(), version = version + 1
                WHERE id = ? AND tenant_id = ? AND status = 'VERIFIED' AND expires_at > now()""", patientId, verificationId, tenantId);
        if (n == 0) {
            Integer already = jdbc.queryForObject("SELECT count(*) FROM abdm_verifications WHERE id = ? AND tenant_id = ? AND status = 'CONSUMED' AND consumed_patient_id = ?",
                    Integer.class, verificationId, tenantId, patientId);
            if (already == null || already == 0) {
                throw new BusinessRuleException("VERIFICATION_NOT_USABLE", "The verification expired or was already used. Verify again.");
            }
        }
    }

    /** Erases shared demographics of verifications that were not used in time. */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(fixedDelayString = "${moms.abdm.expiry-sweep-ms:300000}", initialDelay = 60000)
    public void expireStaleOnSchedule() {
        if (jobLock == null) {
            expireStale();
            return;
        }
        jobLock.runExclusiveInTransaction("abdm.verification-expiry", java.time.Duration.ofMinutes(10), java.time.Duration.ofMinutes(1), () -> expireStale());
    }

    @Transactional
    public void expireStale() {
        int n = jdbc.update("""
                UPDATE abdm_verifications SET status = 'EXPIRED', profile_cipher = NULL, gateway_txn_cipher = NULL, updated_at = now()
                WHERE status IN ('OTP_SENT', 'VERIFIED') AND expires_at < now()""");
        if (n > 0) {
            log.info("Expired unused ABHA verifications count={}", n);
        }
    }

    private void close(UUID id, String status, String reason) {
        jdbc.update("""
                UPDATE abdm_verifications SET status = ?, failure_reason = COALESCE(?, failure_reason), profile_cipher = NULL,
                  gateway_txn_cipher = NULL, updated_at = now() WHERE id = ?""", status, reason, id);
    }

    static ProfileView view(Profile p) {
        return new ProfileView(p.abhaNumber() == null ? null : AbhaFormat.mask(p.abhaNumber()),
                p.abhaAddress() == null ? null : AbhaFormat.mask(p.abhaAddress()), p.fullName(), p.gender(), p.yearOfBirth());
    }
}
