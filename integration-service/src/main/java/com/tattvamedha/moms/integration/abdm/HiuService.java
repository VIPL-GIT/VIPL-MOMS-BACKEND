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
import com.tattvamedha.moms.integration.abdm.gateway.MockAbdmGateway;
import com.tattvamedha.moms.integration.service.SecretCipher;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * HIU (milestone 3): records from other healthcare providers, only with the patient's consent through ABDM.
 *
 * <ul>
 *   <li>A consent request names the purpose, record kinds, the period of records and when the data must be erased.</li>
 *   <li>Only the patient grants or denies it, in their ABHA app; the hospital never grants consent on their behalf.
 *       In mock mode a clearly labelled simulator stands in for the patient's decision, and every artefact and
 *       record it produces carries {@code simulated = true}.</li>
 *   <li>Records are readable only while their consent artefact is GRANTED and before its erase time. Revocation or
 *       expiry erases the stored content (kept: the metadata line, for the audit trail).</li>
 *   <li>External records are shown with their provenance ("Source: ABDM — External Healthcare Provider", and the
 *       provider's name) and are never presented as this hospital's reports.</li>
 * </ul>
 */
@Service
public class HiuService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(HiuService.class);
    public static final String PROVENANCE = "Source: ABDM — External Healthcare Provider";
    static final Set<String> HI_TYPES = Set.of("OPConsultation", "Prescription", "DiagnosticReport", "DischargeSummary",
            "ImmunizationRecord", "HealthDocumentRecord", "WellnessRecord");
    static final Set<String> PURPOSES = Set.of("CAREMGT", "BTG", "PUBHLTH", "HPAYMT", "DSRCH", "PATRQT");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final AbdmSettingsService settings;
    private final CareContextService careContexts;
    private final ReferenceDataClient references;
    private final SecretCipher cipher;
    private final AbdmActivityLog activity;
    private final AuditPublisher audit;

    public HiuService(JdbcTemplate jdbc, AbdmSettingsService settings, CareContextService careContexts, ReferenceDataClient references,
                      SecretCipher cipher, AbdmActivityLog activity, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.careContexts = careContexts;
        this.references = references;
        this.cipher = cipher;
        this.activity = activity;
        this.audit = audit;
    }

    public record ConsentRequestInput(String purposeCode, List<String> hiTypes, LocalDate dateFrom, LocalDate dateTo,
                                      Integer eraseAfterDays, String reason) {
    }

    public record Artefact(UUID id, String sourceHipId, String sourceHipName, String status, boolean simulated, LocalDate accessFrom,
                           LocalDate accessTo, Instant dataEraseAt, Instant grantedAt, Instant revokedAt) {
    }

    public record ConsentRequest(UUID id, UUID patientId, String environment, boolean simulated, String purposeCode, List<String> hiTypes,
                                 LocalDate dateFrom, LocalDate dateTo, Instant dataEraseAt, String status, String statusLabel,
                                 String statusReason, String requestedByName, String reason, Instant createdAt,
                                 List<Artefact> artefacts, int recordCount) {
    }

    public record ExternalRecordSummary(UUID id, UUID consentRequestId, String sourceHipId, String sourceHipName, String hiType,
                                        String title, LocalDate recordDate, Instant receivedAt, boolean simulated, String provenance) {
    }

    public record ExternalRecord(ExternalRecordSummary summary, Map<String, Object> document, Instant availableUntil) {
    }

    // ------------------------------------------------------------------------------------------------ requests

    @Transactional
    public ConsentRequest create(Scope scope, UUID patientId, ConsentRequestInput in) {
        AbdmSettingsService.Active active = settings.require(scope.tenantId(), scope.hospitalId(), "HIU");
        String purpose = in.purposeCode() == null ? "CAREMGT" : in.purposeCode();
        if (!PURPOSES.contains(purpose)) {
            throw new BusinessRuleException("INVALID_PURPOSE", "Choose a purpose of use.");
        }
        List<String> types = in.hiTypes() == null ? List.of() : in.hiTypes().stream().distinct().toList();
        if (types.isEmpty() || !HI_TYPES.containsAll(types)) {
            throw new BusinessRuleException("INVALID_HI_TYPES", "Choose the kinds of records to request.");
        }
        LocalDate today = LocalDate.now(ScanShareService.HOSPITAL_ZONE);
        LocalDate from = in.dateFrom() == null ? today.minusYears(1) : in.dateFrom();
        LocalDate to = in.dateTo() == null ? today : in.dateTo();
        if (from.isAfter(to) || to.isAfter(today)) {
            throw new BusinessRuleException("INVALID_PERIOD", "The records period must end today or earlier and start before it ends.");
        }
        int days = in.eraseAfterDays() == null ? active.settings().defaultConsentDays() : in.eraseAfterDays();
        if (days < 1 || days > 365) {
            throw new BusinessRuleException("INVALID_ERASE_PERIOD", "Keep the records for 1 to 365 days.");
        }
        if (in.reason() == null || in.reason().trim().length() < 5) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the records are needed (shown in the audit trail).");
        }
        references.activePatient(scope, patientId);
        Map<String, Object> identity = careContexts.linkedIdentity(scope, patientId);
        Instant eraseAt = Instant.now().plus(days, ChronoUnit.DAYS);
        String hiuId = active.settings().hiuId() == null ? (active.simulated() ? "MOCK-HIU" : null) : active.settings().hiuId();
        AbdmGateway.ConsentResult r;
        try {
            r = active.gateway().requestConsent(hiuId, (String) identity.get("abhaAddress"),
                    new AbdmGateway.ConsentDraft(purpose, types, from, to, eraseAt, ActorResolver.currentDisplayName()));
        } catch (AbdmUnavailableException e) {
            activity.record(scope.tenantId(), scope.hospitalId(), patientId, "CONSENT_REQUEST", "FAILED", active.environment(), e.getMessage());
            throw new BusinessRuleException(e.code(), e.getMessage());
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO abdm_consent_requests (id, tenant_id, hospital_id, patient_id, environment, purpose_code, hi_types, date_from, date_to,
                  data_erase_at, status, gateway_request_id, gateway_consent_request_id, requested_by, requested_by_name, reason, status_reason,
                  created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), 0)""",
                id, scope.tenantId(), scope.hospitalId(), patientId, active.environment(), purpose, String.join(",", types), from, to,
                Timestamp.from(eraseAt), r.accepted() ? "REQUESTED" : "FAILED", r.gatewayRequestId(), r.consentRequestId(),
                ActorResolver.currentUserIdOrNull(), ActorResolver.currentDisplayName(), in.reason().trim(), r.message());
        activity.record(scope.tenantId(), scope.hospitalId(), patientId, "CONSENT_REQUEST", r.accepted() ? "OK" : "FAILED",
                active.environment(), purpose + " " + String.join(",", types));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "ABDM_CONSENT_REQUESTED", "AbdmConsentRequest", id,
                patientId, "Consent requested for external records" + (active.simulated() ? " (mock)" : ""));
        return get(scope, id);
    }

    public List<ConsentRequest> list(Scope scope, UUID patientId) {
        enforceExpiry();
        return jdbc.queryForList("""
                SELECT id FROM abdm_consent_requests WHERE tenant_id = ? AND hospital_id = ? AND patient_id = ? ORDER BY created_at DESC LIMIT 100""",
                UUID.class, scope.tenantId(), scope.hospitalId(), patientId).stream().map(id -> get(scope, id)).toList();
    }

    /** Patient app: requests made about this patient, in any hospital of the organisation. */
    public List<ConsentRequest> listForPatient(UUID tenantId, UUID patientId) {
        enforceExpiry();
        return jdbc.queryForList("SELECT id FROM abdm_consent_requests WHERE tenant_id = ? AND patient_id = ? ORDER BY created_at DESC LIMIT 100",
                UUID.class, tenantId, patientId).stream().map(id -> load(tenantId, null, id)).toList();
    }

    public ConsentRequest get(Scope scope, UUID id) {
        return load(scope.tenantId(), scope.hospitalId(), id);
    }

    /** Staff withdraw a request the patient has not answered. */
    @Transactional
    public ConsentRequest cancel(Scope scope, UUID id) {
        ConsentRequest c = get(scope, id);
        if (!"REQUESTED".equals(c.status())) {
            throw new BusinessRuleException("CONSENT_NOT_PENDING", "Only a pending request can be withdrawn.");
        }
        setStatus(id, "CANCELLED", "Withdrawn by the hospital");
        activity.record(scope.tenantId(), scope.hospitalId(), c.patientId(), "CONSENT_REQUEST_WITHDRAWN", "OK", c.environment(), null);
        return get(scope, id);
    }

    // ------------------------------------------------------------------------------------------------ mock decisions

    /** Mock only: stands in for the patient's decision in the ABHA app. Labelled as simulated everywhere. */
    @Transactional
    public ConsentRequest simulateDecision(Scope scope, UUID id, String decision) {
        ConsentRequest c = get(scope, id);
        requireMock(c);
        if (!"REQUESTED".equals(c.status())) {
            throw new BusinessRuleException("CONSENT_NOT_PENDING", "This request has already been answered.");
        }
        if ("DENY".equals(decision)) {
            setStatus(id, "DENIED", "Denied in the simulator (mock)");
        } else if ("GRANT".equals(decision)) {
            jdbc.update("""
                    INSERT INTO abdm_consent_artefacts (id, tenant_id, hospital_id, consent_request_id, artefact_ref, source_hip_id, source_hip_name,
                      hi_types, access_from, access_to, data_erase_at, status, simulated, granted_at, created_at, updated_at, version)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'GRANTED', TRUE, now(), now(), now(), 0)""",
                    UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), id, "mock-ca-" + UUID.randomUUID(), MockAbdmGateway.EXTERNAL_HIP_ID,
                    MockAbdmGateway.EXTERNAL_HIP_NAME, String.join(",", c.hiTypes()), c.dateFrom(), c.dateTo(), Timestamp.from(c.dataEraseAt()));
            setStatus(id, "GRANTED", "Granted in the simulator (mock) — not a real ABDM consent");
        } else {
            throw new BusinessRuleException("INVALID_DECISION", "Choose grant or deny.");
        }
        activity.record(scope.tenantId(), scope.hospitalId(), c.patientId(), "CONSENT_" + decision + "_SIMULATED", "OK", "MOCK", null);
        return get(scope, id);
    }

    /** Mock only: the patient revokes a granted consent. Stored content is erased at once. */
    @Transactional
    public ConsentRequest simulateRevocation(Scope scope, UUID id) {
        ConsentRequest c = get(scope, id);
        requireMock(c);
        if (!"GRANTED".equals(c.status())) {
            throw new BusinessRuleException("CONSENT_NOT_GRANTED", "Only a granted consent can be revoked.");
        }
        jdbc.update("UPDATE abdm_consent_artefacts SET status = 'REVOKED', revoked_at = now(), updated_at = now() WHERE consent_request_id = ? AND status = 'GRANTED'", id);
        int purged = purge("consent_request_id = ?", id, "Consent revoked by the patient");
        setStatus(id, "REVOKED", "Revoked in the simulator (mock)");
        activity.record(scope.tenantId(), scope.hospitalId(), c.patientId(), "CONSENT_REVOKED_SIMULATED", "OK", "MOCK", purged + " record(s) erased");
        return get(scope, id);
    }

    // ------------------------------------------------------------------------------------------------ data

    @Transactional
    public ConsentRequest fetch(Scope scope, UUID id) {
        enforceExpiry();
        ConsentRequest c = get(scope, id);
        if (!"GRANTED".equals(c.status())) {
            throw new BusinessRuleException("CONSENT_NOT_GRANTED", "Records can be fetched only while the patient's consent is granted.");
        }
        AbdmSettingsService.Active active = settings.require(scope.tenantId(), scope.hospitalId(), "HIU");
        if (!active.environment().equals(c.environment())) {
            throw new BusinessRuleException("ENVIRONMENT_CHANGED", "This consent belongs to a different ABDM environment (" + c.environment() + ").");
        }
        Map<String, Object> identity = careContexts.linkedIdentity(scope, c.patientId());
        int stored = 0;
        for (Artefact a : c.artefacts()) {
            if (!"GRANTED".equals(a.status())) {
                continue;
            }
            String ref = jdbc.queryForObject("SELECT artefact_ref FROM abdm_consent_artefacts WHERE id = ?", String.class, a.id());
            List<AbdmGateway.FetchedRecord> fetched;
            try {
                fetched = active.gateway().fetchHealthInformation(active.settings().hiuId(), ref, (String) identity.get("abhaAddress"),
                        c.hiTypes(), a.accessFrom(), a.accessTo());
            } catch (AbdmUnavailableException e) {
                activity.record(scope.tenantId(), scope.hospitalId(), c.patientId(), "HEALTH_INFORMATION_FETCH", "FAILED", c.environment(), e.getMessage());
                throw new BusinessRuleException(e.code(), e.getMessage());
            }
            for (AbdmGateway.FetchedRecord f : fetched) {
                if (!c.hiTypes().contains(f.hiType())) {
                    continue; // never keep more than the patient consented to
                }
                stored += jdbc.update("""
                        INSERT INTO abdm_external_records (id, tenant_id, hospital_id, patient_id, artefact_id, source_hip_id, source_hip_name,
                          care_context_reference, hi_type, title, record_date, content_cipher, status, simulated, received_at, created_at, updated_at, version)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'AVAILABLE', ?, now(), now(), now(), 0)
                        ON CONFLICT (artefact_id, care_context_reference) DO NOTHING""",
                        UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), c.patientId(), a.id(), f.sourceHipId(), f.sourceHipName(),
                        f.careContextReference(), f.hiType(), f.title(), f.recordDate(), cipher.encrypt(f.fhirBundleJson()), a.simulated());
            }
        }
        activity.record(scope.tenantId(), scope.hospitalId(), c.patientId(), "HEALTH_INFORMATION_FETCH", "OK", c.environment(), stored + " new record(s)");
        return get(scope, id);
    }

    public List<ExternalRecordSummary> records(Scope scope, UUID patientId) {
        enforceExpiry();
        return jdbc.query("""
                SELECT r.id, a.consent_request_id, r.source_hip_id, r.source_hip_name, r.hi_type, r.title, r.record_date, r.received_at, r.simulated
                FROM abdm_external_records r JOIN abdm_consent_artefacts a ON a.id = r.artefact_id
                WHERE r.tenant_id = ? AND r.hospital_id = ? AND r.patient_id = ? AND r.status = 'AVAILABLE'
                  AND a.status = 'GRANTED' AND a.data_erase_at > now()
                ORDER BY r.record_date DESC NULLS LAST, r.received_at DESC""",
                (rs, i) -> new ExternalRecordSummary(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getTimestamp(8).toInstant(), rs.getBoolean(9), PROVENANCE),
                scope.tenantId(), scope.hospitalId(), patientId);
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public ExternalRecord record(Scope scope, UUID recordId) {
        enforceExpiry();
        var row = jdbc.query("""
                SELECT r.id, a.consent_request_id, r.source_hip_id, r.source_hip_name, r.hi_type, r.title, r.record_date, r.received_at,
                       r.simulated, r.content_cipher, r.patient_id, a.data_erase_at
                FROM abdm_external_records r JOIN abdm_consent_artefacts a ON a.id = r.artefact_id
                WHERE r.id = ? AND r.tenant_id = ? AND r.hospital_id = ? AND r.status = 'AVAILABLE' AND a.status = 'GRANTED' AND a.data_erase_at > now()""",
                rs -> rs.next() ? new Object[] {
                        new ExternalRecordSummary(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                                rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getTimestamp(8).toInstant(),
                                rs.getBoolean(9), PROVENANCE),
                        rs.getString(10), rs.getObject(11, UUID.class), rs.getTimestamp(12).toInstant()} : null,
                recordId, scope.tenantId(), scope.hospitalId());
        if (row == null) {
            throw new ResourceNotFoundException("EXTERNAL_RECORD_UNAVAILABLE",
                    "This record is not available: the consent expired or was revoked, or the record does not exist.");
        }
        UUID patientId = (UUID) row[2];
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "ABDM_EXTERNAL_RECORD_VIEWED", "AbdmExternalRecord",
                recordId, patientId, "External record viewed under ABDM consent");
        activity.record(scope.tenantId(), scope.hospitalId(), patientId, "EXTERNAL_RECORD_VIEWED", "OK", null, null);
        return new ExternalRecord((ExternalRecordSummary) row[0], JSON.readValue(cipher.decrypt((String) row[1]), Map.class), (Instant) row[3]);
    }

    /** Expired artefacts: status EXPIRED and stored content erased. Runs on every read and hourly. */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(fixedDelayString = "${moms.abdm.consent-sweep-ms:3600000}", initialDelay = 120000)
    public void enforceExpiryOnSchedule() {
        if (jobLock == null) {
            enforceExpiry();
            return;
        }
        jobLock.runExclusiveInTransaction("abdm.consent-expiry", java.time.Duration.ofMinutes(30), java.time.Duration.ofMinutes(1), () -> enforceExpiry());
    }

    @Transactional
    public void enforceExpiry() {
        List<UUID> expired = jdbc.queryForList(
                "UPDATE abdm_consent_artefacts SET status = 'EXPIRED', updated_at = now() WHERE status = 'GRANTED' AND data_erase_at <= now() RETURNING consent_request_id",
                UUID.class);
        for (UUID requestId : expired.stream().distinct().toList()) {
            int n = purge("consent_request_id = ?", requestId, "Consent period ended");
            jdbc.update("""
                    UPDATE abdm_consent_requests SET status = 'EXPIRED', status_reason = 'Consent period ended; records erased', updated_at = now()
                    WHERE id = ? AND status = 'GRANTED' AND NOT EXISTS (SELECT 1 FROM abdm_consent_artefacts WHERE consent_request_id = ? AND status = 'GRANTED')""",
                    requestId, requestId);
            log.info("ABDM consent expired consentRequestId={} recordsErased={}", requestId, n);
        }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private int purge(String artefactCondition, UUID value, String reason) {
        return jdbc.update("""
                UPDATE abdm_external_records SET status = 'PURGED', content_cipher = NULL, purged_at = now(), purge_reason = ?, updated_at = now()
                WHERE status = 'AVAILABLE' AND artefact_id IN (SELECT id FROM abdm_consent_artefacts WHERE""" + " " + artefactCondition + ")", reason, value);
    }

    private void setStatus(UUID id, String status, String reason) {
        jdbc.update("UPDATE abdm_consent_requests SET status = ?, status_reason = ?, updated_at = now(), version = version + 1 WHERE id = ?",
                status, reason, id);
    }

    private static void requireMock(ConsentRequest c) {
        if (!c.simulated()) {
            throw new BusinessRuleException("SIMULATION_MOCK_ONLY",
                    "Only the patient can grant, deny or revoke consent, in their ABHA app. Simulation is available in mock mode only.");
        }
    }

    private ConsentRequest load(UUID tenantId, UUID hospitalIdOrNull, UUID id) {
        ConsentRequest c = jdbc.query("""
                SELECT id, patient_id, environment, purpose_code, hi_types, date_from, date_to, data_erase_at, status, status_reason,
                       requested_by_name, reason, created_at,
                       (SELECT count(*) FROM abdm_external_records r JOIN abdm_consent_artefacts a ON a.id = r.artefact_id
                        WHERE a.consent_request_id = c.id AND r.status = 'AVAILABLE')
                FROM abdm_consent_requests c WHERE id = ? AND tenant_id = ? AND (?::uuid IS NULL OR hospital_id = ?::uuid)""",
                rs -> rs.next() ? new ConsentRequest(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        "MOCK".equals(rs.getString(3)), rs.getString(4), Arrays.asList(rs.getString(5).split(",")),
                        rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), rs.getTimestamp(8).toInstant(), rs.getString(9),
                        label(rs.getString(9), "MOCK".equals(rs.getString(3))), rs.getString(10), rs.getString(11), rs.getString(12),
                        rs.getTimestamp(13).toInstant(), List.of(), rs.getInt(14)) : null,
                id, tenantId, hospitalIdOrNull, hospitalIdOrNull);
        if (c == null) {
            throw new ResourceNotFoundException("Consent request");
        }
        List<Artefact> artefacts = new ArrayList<>(jdbc.query("""
                SELECT id, source_hip_id, source_hip_name, status, simulated, access_from, access_to, data_erase_at, granted_at, revoked_at
                FROM abdm_consent_artefacts WHERE consent_request_id = ? ORDER BY granted_at""",
                (rs, i) -> new Artefact(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                        rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), rs.getTimestamp(8).toInstant(),
                        rs.getTimestamp(9).toInstant(), rs.getTimestamp(10) == null ? null : rs.getTimestamp(10).toInstant()), id));
        return new ConsentRequest(c.id(), c.patientId(), c.environment(), c.simulated(), c.purposeCode(), c.hiTypes(), c.dateFrom(), c.dateTo(),
                c.dataEraseAt(), c.status(), c.statusLabel(), c.statusReason(), c.requestedByName(), c.reason(), c.createdAt(), artefacts,
                c.recordCount());
    }

    static String label(String status, boolean simulated) {
        String base = switch (status) {
            case "REQUESTED" -> "Waiting for the patient";
            case "GRANTED" -> "Granted";
            case "DENIED" -> "Denied";
            case "EXPIRED" -> "Expired";
            case "REVOKED" -> "Revoked by the patient";
            case "CANCELLED" -> "Withdrawn";
            default -> "Failed";
        };
        return simulated && !"FAILED".equals(status) && !"CANCELLED".equals(status) ? base + " (simulated — mock)" : base;
    }
}
