package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.history.HistoryEvent;
import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway.AbdmUnavailableException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HIP (milestone 2): the patient's records at this hospital, grouped into ABDM care contexts, linked to their ABHA
 * and served as FHIR documents.
 *
 * <p>Care contexts are read from the owning services' timelines (released records only, the patient-app view) and
 * recorded here with a stable reference; nothing clinical is copied. Eligible records: completed OP consultations,
 * issued prescriptions, verified lab results, verified imaging reports and discharges.
 */
@Service
public class CareContextService {

    private static final Logger log = LoggerFactory.getLogger(CareContextService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy").withZone(ZoneId.of("Asia/Kolkata"));

    /** Owning service, path prefix and timeline categories to read. */
    static final List<String[]> SOURCES = List.of(
            new String[] {"treatment-service", "/api/v1/treatments", "CONSULTATION,PRESCRIPTION"},
            new String[] {"laboratory-service", "/api/v1/laboratory", "INVESTIGATION"},
            new String[] {"radiology-service", "/api/v1/radiology", "INVESTIGATION"},
            new String[] {"admission-service", "/api/v1/admissions", "ADMISSION"},
            new String[] {"telemedicine-service", "/api/v1/telemedicine", "REFERRAL"});

    /** Timeline event type → reference prefix, HI type and label. */
    static final Map<String, String[]> ELIGIBLE = Map.of(
            "ENCOUNTER_COMPLETED", new String[] {"OPD", "OPConsultation", "OP consultation"},
            "PRESCRIPTION_ISSUED", new String[] {"RX", "Prescription", "Prescription"},
            "LAB_RESULT_VERIFIED", new String[] {"LAB", "DiagnosticReport", "Lab report"},
            "IMAGING_REPORT_VERIFIED", new String[] {"RAD", "DiagnosticReport", "Imaging report"},
            "DISCHARGED", new String[] {"IPD", "DischargeSummary", "Discharge summary"},
            "TELE_REFERRAL_ADVISED", new String[] {"TELE", "OPConsultation", "Teleconsultation advice"});

    private final JdbcTemplate jdbc;
    private final InternalServiceClient services;
    private final AbdmSettingsService settings;
    private final ReferenceDataClient references;
    private final AbdmActivityLog activity;
    private final AuditPublisher audit;

    public CareContextService(JdbcTemplate jdbc, InternalServiceClient services, AbdmSettingsService settings,
                              ReferenceDataClient references, AbdmActivityLog activity, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.services = services;
        this.settings = settings;
        this.references = references;
        this.activity = activity;
        this.audit = audit;
    }

    public record CareContext(UUID id, String reference, String display, String hiType, String sourceService, Instant recordDate,
                              String linkStatus, String environment, Instant linkedAt, String linkError) {
    }

    public record Refresh(List<CareContext> careContexts, List<String> unavailable, int added) {
    }

    /** Reads the timelines and records any new eligible care contexts; returns the full list. */
    @Transactional
    public Refresh refresh(Scope scope, UUID patientId) {
        settings.require(scope.tenantId(), scope.hospitalId(), "HIP");
        references.activePatient(scope, patientId);
        List<String> unavailable = new ArrayList<>();
        int added = 0;
        for (String[] s : SOURCES) {
            String path = s[1] + "/internal/history/events?limit=100&patientAudience=true&patientId=" + patientId
                    + "&hospitalId=" + scope.hospitalId() + "&categories=" + s[2];
            HistoryPage page;
            try {
                page = services.getOptional(s[0], path, scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<HistoryPage>>() { }).map(ApiResponse::data).orElse(null);
            } catch (RuntimeException e) {
                log.warn("Care-context source unavailable service={} error={}", s[0], e.getClass().getSimpleName());
                unavailable.add(s[0]);
                continue;
            }
            if (page == null) {
                continue;
            }
            for (HistoryEvent e : page.events()) {
                added += record(scope, patientId, e);
            }
        }
        return new Refresh(list(scope, patientId), unavailable, added);
    }

    /** One timeline event → care context (idempotent on the reference). Package-visible for tests. */
    int record(Scope scope, UUID patientId, HistoryEvent e) {
        String[] kind = ELIGIBLE.get(e.eventType());
        if (kind == null || e.entityId() == null || !patientId.equals(e.patientId())
                || (e.hospitalId() != null && !scope.hospitalId().equals(e.hospitalId()))) {
            return 0;
        }
        Instant when = e.occurredAt() == null ? Instant.now() : e.occurredAt();
        String display = kind[2] + ", " + DAY.format(when) + (e.summary() == null || e.summary().isBlank() ? "" : " — " + e.summary());
        return jdbc.update("""
                INSERT INTO abdm_care_contexts (id, tenant_id, hospital_id, patient_id, reference, display, hi_type, source_service,
                  source_event_type, source_entity_type, source_entity_id, encounter_id, record_date, link_status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'NOT_LINKED', now(), now(), 0)
                ON CONFLICT (tenant_id, hospital_id, reference) DO NOTHING""",
                UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), patientId, kind[0] + "-" + e.entityId(),
                display.length() > 200 ? display.substring(0, 199) + "…" : display, kind[1], e.sourceService() == null ? "unknown" : e.sourceService(),
                e.eventType(), e.entityType(), e.entityId(), e.encounterId(), Timestamp.from(when));
    }

    public List<CareContext> list(Scope scope, UUID patientId) {
        return jdbc.query("""
                SELECT id, reference, display, hi_type, source_service, record_date, link_status, environment, linked_at, link_error
                FROM abdm_care_contexts WHERE tenant_id = ? AND hospital_id = ? AND patient_id = ? ORDER BY record_date DESC LIMIT 200""",
                (rs, i) -> new CareContext(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8),
                        rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(), rs.getString(10)),
                scope.tenantId(), scope.hospitalId(), patientId);
    }

    /** HIP-initiated linking to the patient's linked ABHA. */
    @Transactional
    public List<CareContext> link(Scope scope, UUID patientId, List<UUID> ids) {
        AbdmSettingsService.Active active = settings.require(scope.tenantId(), scope.hospitalId(), "HIP");
        if (ids == null || ids.isEmpty()) {
            throw new BusinessRuleException("CARE_CONTEXTS_REQUIRED", "Choose the records to link.");
        }
        Map<String, Object> identity = linkedIdentity(scope, patientId);
        List<CareContext> chosen = list(scope, patientId).stream().filter(c -> ids.contains(c.id()) && !"LINKED".equals(c.linkStatus())).toList();
        if (chosen.isEmpty()) {
            return list(scope, patientId);
        }
        String hipId = active.settings().hipId() == null ? (active.simulated() ? "MOCK-HIP" : null) : active.settings().hipId();
        AbdmGateway.LinkResult result;
        try {
            result = active.gateway().linkCareContexts(hipId, (String) identity.get("abhaAddress"), patientId.toString(),
                    chosen.stream().map(c -> new AbdmGateway.CareContextRef(c.reference(), c.display(), c.hiType())).toList());
        } catch (AbdmUnavailableException e) {
            activity.record(scope.tenantId(), scope.hospitalId(), patientId, "CARE_CONTEXT_LINK", "FAILED", active.environment(), e.getMessage());
            throw new BusinessRuleException(e.code(), e.getMessage());
        }
        for (CareContext c : chosen) {
            jdbc.update("""
                    UPDATE abdm_care_contexts SET link_status = ?, environment = ?, linked_at = CASE WHEN ? THEN now() ELSE linked_at END,
                      link_error = ?, updated_at = now(), version = version + 1 WHERE id = ?""",
                    result.linked() ? "LINKED" : "FAILED", active.environment(), result.linked(), result.linked() ? null : result.message(), c.id());
        }
        activity.record(scope.tenantId(), scope.hospitalId(), patientId, "CARE_CONTEXT_LINK", result.linked() ? "OK" : "FAILED",
                active.environment(), chosen.size() + " record(s). " + result.message());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.EXPORT, "ABDM_CARE_CONTEXTS_LINKED", "Patient", patientId, patientId,
                chosen.size() + " care context(s) linked to ABHA" + (active.simulated() ? " in the simulator (mock)" : ""));
        return list(scope, patientId);
    }

    /** FHIR document for one care context (preview for staff; the same document a data request would carry). */
    @Transactional
    public Map<String, Object> fhir(Scope scope, UUID careContextId) {
        AbdmSettingsService.Settings s = settings.get(scope.tenantId(), scope.hospitalId());
        var row = jdbc.query("""
                SELECT patient_id, reference, display, hi_type, record_date FROM abdm_care_contexts WHERE id = ? AND tenant_id = ? AND hospital_id = ?""",
                rs -> rs.next() ? new Object[] {rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getTimestamp(5).toInstant()} : null, careContextId, scope.tenantId(), scope.hospitalId());
        if (row == null) {
            throw new ResourceNotFoundException("Care context");
        }
        UUID patientId = (UUID) row[0];
        ReferenceDataClient.PatientRef patient = references.activePatient(scope, patientId);
        String display = (String) row[2];
        int dash = display.indexOf(" — ");
        String summary = dash < 0 ? display : display.substring(dash + 3);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.EXPORT, "ABDM_FHIR_DOCUMENT_VIEWED", "Patient", patientId, patientId,
                "FHIR document prepared for care context " + row[1]);
        return AbdmFhirMapper.documentBundle(new AbdmFhirMapper.CareContextFacts((String) row[1], display, (String) row[3], (Instant) row[4],
                summary, null), patient, scope.hospitalId(), s.hipName(), s.hipId());
    }

    Map<String, Object> linkedIdentity(Scope scope, UUID patientId) {
        return services.getOptional("healthcare-consumer-service", "/api/v1/healthcare-consumers/internal/abha/patients/" + patientId,
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<Map<String, Object>>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new BusinessRuleException("ABHA_NOT_LINKED", "Link and confirm the patient's ABHA first."));
    }
}
