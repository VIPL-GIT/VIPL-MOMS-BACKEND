package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.integration.abdm.gateway.MockAbdmGateway;
import com.tattvamedha.moms.integration.service.SecretCipher;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scan & Share at reception: the patient scans the facility's ABDM QR in their ABHA app and shares their profile;
 * ABDM delivers it to the facility (callback) and the patient gets a token number. Reception then opens the
 * matching record, verifies and links an existing record, or registers a new patient from the shared details.
 *
 * <p>The facility QR identifies the facility to ABDM. It is a different thing from the patient wristband barcode,
 * which identifies an admitted patient inside the hospital and never leaves it.
 */
@Service
public class ScanShareService {

    private static final Logger log = LoggerFactory.getLogger(ScanShareService.class);
    static final ZoneId HOSPITAL_ZONE = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final AbdmSettingsService settings;
    private final AbhaVerificationService verifications;
    private final SecretCipher cipher;
    private final AbdmActivityLog activity;
    private final InternalServiceClient services;
    private final AbdmCallbackGuard guard;

    public ScanShareService(JdbcTemplate jdbc, AbdmSettingsService settings, AbhaVerificationService verifications, SecretCipher cipher,
                            AbdmActivityLog activity, InternalServiceClient services, AbdmCallbackGuard guard) {
        this.guard = guard;
        this.jdbc = jdbc;
        this.settings = settings;
        this.verifications = verifications;
        this.cipher = cipher;
        this.activity = activity;
        this.services = services;
    }

    public record SharedProfile(String abhaNumber, String abhaAddress, String fullName, String gender, Integer yearOfBirth,
                                String mobileMasked) {
    }

    public record Token(UUID id, String tokenNumber, String counterCode, String status, String displayName, String gender,
                        Integer yearOfBirth, String abhaAddressMasked, String abhaNumberMasked, UUID verificationId,
                        UUID matchedPatientId, String environment, boolean simulated, Instant receivedAt,
                        List<Map<String, Object>> matches) {
    }

    public record FacilityQr(String environment, boolean available, String shareUrl, String message) {
    }

    /** Handles one share (callback or simulator). Idempotent on the gateway request ID. */
    @Transactional
    public Token receive(UUID tenantId, UUID hospitalId, String environment, String requestId, String counterCode, SharedProfile p) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 80) {
            throw new BusinessRuleException("INVALID_REQUEST_ID", "A share must carry a request ID.");
        }
        UUID existing = jdbc.query("SELECT id FROM abdm_scan_share_tokens WHERE tenant_id = ? AND hospital_id = ? AND gateway_request_id = ?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, hospitalId, requestId);
        if (existing != null) {
            return token(tenantId, hospitalId, existing, false);
        }
        if (p == null || (p.abhaAddress() == null && p.abhaNumber() == null)) {
            throw new BusinessRuleException("SHARE_WITHOUT_ABHA", "The shared profile carries no ABHA identifier.");
        }
        UUID verificationId = verifications.recordSharedProfile(tenantId, hospitalId, environment,
                new AbhaVerificationService.Profile(p.abhaNumber() == null ? null : AbhaFormat.normalise(p.abhaNumber()),
                        p.abhaAddress() == null ? null : AbhaFormat.normalise(p.abhaAddress()), p.fullName(), p.gender(),
                        p.yearOfBirth(), p.mobileMasked()));
        LocalDate today = LocalDate.now(HOSPITAL_ZONE);
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", "abdm-token:" + hospitalId + ":" + today);
        Integer next = jdbc.queryForObject("SELECT count(*) + 1 FROM abdm_scan_share_tokens WHERE hospital_id = ? AND token_date = ?",
                Integer.class, hospitalId, today);
        String number = String.format("%03d", next == null ? 1 : next);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO abdm_scan_share_tokens (id, tenant_id, hospital_id, counter_code, token_number, token_date, gateway_request_id,
                  environment, verification_id, display_name_cipher, abha_address_masked, abha_number_masked, gender, year_of_birth,
                  status, received_at, expires_at, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'WAITING', now(), ?, now(), now(), 0)""",
                id, tenantId, hospitalId, blank(counterCode) ? null : counterCode.trim(), number, today, requestId, environment, verificationId,
                cipher.encrypt(p.fullName()), p.abhaAddress() == null ? null : AbhaFormat.mask(AbhaFormat.normalise(p.abhaAddress())),
                p.abhaNumber() == null ? null : AbhaFormat.mask(AbhaFormat.normalise(p.abhaNumber())), p.gender(), p.yearOfBirth(),
                java.sql.Timestamp.from(today.plusDays(1).atStartOfDay(HOSPITAL_ZONE).toInstant()));
        activity.record(tenantId, hospitalId, null, "SCAN_SHARE_RECEIVED", "OK", environment, "Token " + number
                + ("MOCK".equals(environment) ? " (mock share)" : ""));
        log.info("Scan & Share profile received tokenId={} token={} environment={}", id, number, environment);
        return token(tenantId, hospitalId, id, false);
    }

    /** Mock only: what ABDM would deliver when a synthetic patient scans the facility QR. */
    @Transactional
    public Token simulate(Scope scope, String identifier, String counterCode) {
        AbdmSettingsService.Active active = settings.require(scope.tenantId(), scope.hospitalId(), "SCAN_SHARE");
        if (!active.simulated()) {
            throw new BusinessRuleException("SIMULATION_MOCK_ONLY", "Simulated shares are available in mock mode only.");
        }
        MockAbdmGateway.MockIdentity m = MockAbdmGateway.find(identifier);
        if (m == null) {
            throw new BusinessRuleException("ABHA_NOT_FOUND", "Choose one of the synthetic test identities.");
        }
        String requestId = "mock-share-" + UUID.randomUUID();
        // The simulator's message passes the same freshness / idempotency checks as a gateway callback.
        guard.admit("simulator/scan-share", requestId, Instant.now().toString(), "MOCK", scope.tenantId(), scope.hospitalId());
        return receive(scope.tenantId(), scope.hospitalId(), "MOCK", requestId, counterCode,
                new SharedProfile(m.abhaNumber(), m.abhaAddress(), m.fullName(), m.gender(), m.yearOfBirth(), m.mobileMasked()));
    }

    public List<Token> queue(Scope scope, String status) {
        settings.require(scope.tenantId(), scope.hospitalId(), "SCAN_SHARE");
        jdbc.update("UPDATE abdm_scan_share_tokens SET status = 'EXPIRED', updated_at = now() WHERE hospital_id = ? AND status = 'WAITING' AND expires_at < now()",
                scope.hospitalId());
        String s = status == null || status.isBlank() ? "WAITING" : status;
        if (!Set.of("WAITING", "LINKED", "REGISTERED", "DISMISSED", "EXPIRED", "ALL").contains(s)) {
            throw new BusinessRuleException("INVALID_STATUS", "Unknown token status.");
        }
        List<UUID> ids = jdbc.queryForList("""
                SELECT id FROM abdm_scan_share_tokens WHERE tenant_id = ? AND hospital_id = ? AND (? = 'ALL' OR status = ?)
                ORDER BY received_at DESC LIMIT 100""", UUID.class, scope.tenantId(), scope.hospitalId(), s, s);
        List<Token> out = new ArrayList<>();
        for (UUID id : ids) {
            out.add(token(scope.tenantId(), scope.hospitalId(), id, "WAITING".equals(s)));
        }
        return out;
    }

    public Token get(Scope scope, UUID tokenId) {
        return token(scope.tenantId(), scope.hospitalId(), tokenId, true);
    }

    @Transactional
    public Token close(Scope scope, UUID tokenId, String outcome, UUID patientId) {
        if (!Set.of("LINKED", "REGISTERED", "DISMISSED").contains(outcome)) {
            throw new BusinessRuleException("INVALID_OUTCOME", "Choose linked, registered or dismissed.");
        }
        if (!"DISMISSED".equals(outcome) && patientId == null) {
            throw new BusinessRuleException("PATIENT_REQUIRED", "Choose the patient record.");
        }
        int n = jdbc.update("""
                UPDATE abdm_scan_share_tokens SET status = ?, matched_patient_id = COALESCE(?, matched_patient_id), handled_by = ?,
                  handled_at = now(), updated_at = now(), version = version + 1
                WHERE id = ? AND tenant_id = ? AND hospital_id = ? AND status = 'WAITING'""",
                outcome, patientId, ActorResolver.currentUserIdOrNull(), tokenId, scope.tenantId(), scope.hospitalId());
        if (n == 0) {
            throw new BusinessRuleException("TOKEN_CLOSED", "This token was already handled.");
        }
        activity.record(scope.tenantId(), scope.hospitalId(), patientId, "SCAN_SHARE_" + outcome, "OK", null, null);
        return token(scope.tenantId(), scope.hospitalId(), tokenId, false);
    }

    /**
     * The facility QR content. In the ABDM sandbox the share URL carries the HIP ID and a counter code (format from
     * the ABDM sandbox documentation); in production the QR is issued in the Health Facility Registry.
     */
    public FacilityQr facilityQr(Scope scope, String counterCode) {
        AbdmSettingsService.Settings s = settings.get(scope.tenantId(), scope.hospitalId());
        return switch (s.environment()) {
            case "MOCK" -> new FacilityQr("MOCK", false, null,
                    "Mock mode has no scannable facility QR. Use \"Simulate a share\" to rehearse the reception steps.");
            case "SANDBOX" -> s.hipId() == null ? new FacilityQr("SANDBOX", false, null, "Enter the HIP ID in Settings → ABDM / ABHA Integration first.")
                    : new FacilityQr("SANDBOX", true, "https://phrsbx.abdm.gov.in/share-profile?hip-id=" + s.hipId()
                            + "&counter-id=" + (blank(counterCode) ? "1" : counterCode.trim().replaceAll("[^A-Za-z0-9_-]", "")),
                            "Sandbox share link. Receiving shares also needs the ABDM callback, which is not built yet.");
            case "PRODUCTION" -> new FacilityQr("PRODUCTION", false, null,
                    "Print the facility's Scan & Share QR from the Health Facility Registry (facility.abdm.gov.in).");
            default -> new FacilityQr("DISABLED", false, null, "ABDM integration is turned off for this hospital.");
        };
    }

    private Token token(UUID tenantId, UUID hospitalId, UUID id, boolean withMatches) {
        Token t = jdbc.query("""
                SELECT id, token_number, counter_code, status, display_name_cipher, gender, year_of_birth, abha_address_masked,
                       abha_number_masked, verification_id, matched_patient_id, environment, received_at
                FROM abdm_scan_share_tokens WHERE id = ? AND tenant_id = ? AND hospital_id = ?""",
                rs -> rs.next() ? new Token(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5) == null ? null : cipher.decrypt(rs.getString(5)), rs.getString(6),
                        (Integer) rs.getObject(7), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class),
                        rs.getObject(11, UUID.class), rs.getString(12), "MOCK".equals(rs.getString(12)),
                        rs.getTimestamp(13).toInstant(), List.of()) : null, id, tenantId, hospitalId);
        if (t == null) {
            throw new ResourceNotFoundException("Scan & Share token");
        }
        if (!withMatches || !"WAITING".equals(t.status())) {
            return t;
        }
        return new Token(t.id(), t.tokenNumber(), t.counterCode(), t.status(), t.displayName(), t.gender(), t.yearOfBirth(),
                t.abhaAddressMasked(), t.abhaNumberMasked(), t.verificationId(), t.matchedPatientId(), t.environment(), t.simulated(),
                t.receivedAt(), matches(tenantId, hospitalId, t.verificationId()));
    }

    /** Patient records in this organisation already holding the shared ABHA (exact match, via healthcare-consumer). */
    private List<Map<String, Object>> matches(UUID tenantId, UUID hospitalId, UUID verificationId) {
        AbhaVerificationService.InternalVerification v = verifications.internal(tenantId, verificationId);
        if (!"VERIFIED".equals(v.status())) {
            return List.of();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("abhaNumber", v.abhaNumber());
        body.put("abhaAddress", v.abhaAddress());
        try {
            ApiResponse<List<Map<String, Object>>> r = services.post("healthcare-consumer-service",
                    "/api/v1/healthcare-consumers/internal/abha/match", tenantId, hospitalId, null, body,
                    new ParameterizedTypeReference<ApiResponse<List<Map<String, Object>>>>() { });
            return r == null || r.data() == null ? List.of() : r.data();
        } catch (RuntimeException e) {
            log.warn("Scan & Share match lookup failed error={}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
