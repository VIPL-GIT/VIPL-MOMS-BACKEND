package com.tattvamedha.moms.records.external;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.records.files.FileService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports from outside diagnostic centres. A patient uploads them in the MOMS Patient app (or staff record one the
 * patient brought on paper). They belong to the patient within the organisation, not to one hospital, and are always
 * labelled as not verified by this hospital: reviewing one adds a doctor's note, it never turns it into a result.
 */
@Service
public class ExternalReportService {

    private static final Logger log = LoggerFactory.getLogger(ExternalReportService.class);
    static final Set<String> CATEGORIES = Set.of("XRAY", "CT", "MRI", "ULTRASOUND", "ECG", "BLOOD_TEST", "PATHOLOGY", "OTHER");
    public static final String LABEL = "Patient-uploaded external report — not verified by this hospital.";

    private final JdbcTemplate jdbc;
    private final FileService files;
    private final ScopeResolver scopes;
    private final ObjectProvider<PatientSelfAccess> selfAccess;
    private final ObjectProvider<InternalServiceClient> client;
    private final AuditPublisher audit;

    public ExternalReportService(JdbcTemplate jdbc, FileService files, ScopeResolver scopes, ObjectProvider<PatientSelfAccess> selfAccess,
                                 ObjectProvider<InternalServiceClient> client, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.files = files;
        this.scopes = scopes;
        this.selfAccess = selfAccess;
        this.client = client;
        this.audit = audit;
    }

    public record SubmitRequest(@NotNull(message = "Choose the patient") UUID patientId,
                                @NotBlank(message = "Choose the report category") String category,
                                @NotBlank(message = "Report title is required") @Size(max = 250) String title,
                                @Size(max = 150) String investigationType,
                                @NotBlank(message = "Diagnostic centre name is required") @Size(max = 250) String diagnosticCenter,
                                @NotNull(message = "Report date is required") @PastOrPresent(message = "The report date cannot be in the future") LocalDate reportDate,
                                @Size(max = 200) String orderingDoctor,
                                @Size(max = 2000) String notes,
                                @NotNull(message = "Attach the report file (PDF or image)") UUID fileId) {
    }

    public record ReviewRequest(@NotBlank(message = "Write your review note") @Size(max = 4000) String note, UUID encounterId) {
    }

    public record ErrorRequest(@NotBlank(message = "Give the reason") @Size(max = 500) String reason) {
    }

    public record Report(UUID id, UUID patientId, String category, String title, String investigationType, String diagnosticCenter,
                         LocalDate reportDate, String orderingDoctor, String notes, UUID fileId, String contentType, Long sizeBytes,
                         String source, String status, String uploadedByName, Instant uploadedAt, Instant lastReviewedAt,
                         String lastReviewedByName, String errorReason, String label) {
    }

    public record Review(UUID id, UUID reportId, String reviewerName, String note, UUID encounterId, Instant reviewedAt) {
    }

    // ------------------------------------------------------------------ patient app

    @Transactional
    public Report submitAsPatient(SubmitRequest r) {
        PatientSelfAccess access = selfAccess.getIfAvailable();
        if (access == null) {
            throw new BusinessRuleException("SELF_SERVICE_UNAVAILABLE", "Uploading is not available right now. Please try again later.");
        }
        PatientSelfAccess.Link link = access.require(r.patientId());
        CurrentActor actor = ActorResolver.current();
        return create(new Scope(link.tenantId(), null, actor), r, "PATIENT_UPLOADED");
    }

    @Transactional(readOnly = true)
    public List<Report> mine(UUID patientId) {
        PatientSelfAccess access = selfAccess.getIfAvailable();
        if (access == null) {
            return List.of();
        }
        List<PatientSelfAccess.Link> links = patientId == null ? access.links() : List.of(access.require(patientId));
        if (links.isEmpty()) {
            return List.of();
        }
        return links.stream().flatMap(l -> jdbc.query("""
                SELECT * FROM external_diagnostic_reports WHERE tenant_id = ? AND patient_id = ? AND status <> 'ENTERED_IN_ERROR'
                ORDER BY report_date DESC, created_at DESC LIMIT 200""", this::row, l.tenantId(), l.patientId()).stream()).toList();
    }

    // ------------------------------------------------------------------ staff

    /** Staff record an outside report the patient brought (same rules and label as a patient upload). */
    @Transactional
    public Report recordAsStaff(SubmitRequest r) {
        Scope scope = scopes.hospitalScope();
        return create(scope, r, "STAFF_RECORDED");
    }

    /** A patient's outside reports for the patient record; every view is audited. */
    @Transactional
    public List<Report> forPatient(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        List<Report> list = jdbc.query("""
                SELECT * FROM external_diagnostic_reports WHERE tenant_id = ? AND patient_id = ?
                ORDER BY report_date DESC, created_at DESC LIMIT 200""", this::row, scope.tenantId(), patientId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "EXTERNAL_REPORTS_VIEWED", "Patient", patientId,
                patientId, list.size() + " report(s)");
        return list;
    }

    @Transactional
    public Review review(UUID reportId, ReviewRequest r) {
        Scope scope = scopes.hospitalScope();
        Report report = find(scope.tenantId(), reportId);
        if ("ENTERED_IN_ERROR".equals(report.status())) {
            throw new InvalidStateTransitionException("This report was marked as entered in error and cannot be reviewed.");
        }
        if (r.encounterId() != null) {
            requireEncounterOfPatient(scope, r.encounterId(), report.patientId());
        }
        CurrentActor actor = scope.actor();
        UUID reviewer = actor.staffId() != null ? actor.staffId() : actor.userId();
        String name = ActorResolver.currentDisplayName();
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO external_report_reviews (id, report_id, tenant_id, hospital_id, reviewer_id, reviewer_name, note, encounter_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", id, reportId, scope.tenantId(), scope.hospitalId(), reviewer, name, r.note().trim(),
                r.encounterId());
        jdbc.update("""
                UPDATE external_diagnostic_reports SET status = 'REVIEWED', last_reviewed_at = now(), last_reviewed_by_name = ?,
                    updated_at = now(), version = version + 1 WHERE id = ?""", name, reportId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "EXTERNAL_REPORT_REVIEWED", "ExternalReport",
                reportId, report.patientId(), r.encounterId() == null ? null : "linked to consultation");
        log.info("External report reviewed reportId={} encounterLinked={}", reportId, r.encounterId() != null);
        return jdbc.query("SELECT * FROM external_report_reviews WHERE id = ?", this::reviewRow, id).get(0);
    }

    @Transactional(readOnly = true)
    public List<Review> reviews(UUID reportId) {
        UUID tenant = currentTenant();
        find(tenant, reportId);
        return jdbc.query("SELECT * FROM external_report_reviews WHERE report_id = ? AND tenant_id = ? ORDER BY created_at",
                this::reviewRow, reportId, tenant);
    }

    /** Wrongly uploaded (wrong patient, unreadable): hidden from the patient app, but the file and history are kept. */
    @Transactional
    public Report markEnteredInError(UUID reportId, ErrorRequest r) {
        Scope scope = scopes.hospitalScope();
        Report report = find(scope.tenantId(), reportId);
        jdbc.update("""
                UPDATE external_diagnostic_reports SET status = 'ENTERED_IN_ERROR', error_reason = ?, updated_at = now(),
                    version = version + 1 WHERE id = ?""", r.reason().trim(), reportId);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "EXTERNAL_REPORT_ENTERED_IN_ERROR", "ExternalReport",
                reportId, report.patientId(), null);
        return find(scope.tenantId(), reportId);
    }

    // ------------------------------------------------------------------ helpers

    private Report create(Scope scope, SubmitRequest r, String source) {
        String category = r.category().trim().toUpperCase(java.util.Locale.ROOT);
        if (!CATEGORIES.contains(category)) {
            throw new BusinessRuleException("REPORT_CATEGORY_INVALID", "Choose a report category from the list.");
        }
        var file = files.attach(r.fileId(), "EXTERNAL_REPORT", r.patientId(), r.patientId(), scope);
        files.confirm(file.id(), r.patientId(), scope);
        UUID id = UUID.randomUUID();
        CurrentActor actor = scope.actor();
        jdbc.update("""
                INSERT INTO external_diagnostic_reports (id, tenant_id, patient_id, hospital_id, category, title, investigation_type,
                    diagnostic_center, report_date, ordering_doctor, notes, file_id, content_type, size_bytes, source, status,
                    uploaded_by, uploaded_by_name)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?, ?)""",
                id, scope.tenantId(), r.patientId(), scope.hospitalId(), category, r.title().trim(), blank(r.investigationType()),
                r.diagnosticCenter().trim(), r.reportDate(), blank(r.orderingDoctor()), blank(r.notes()), file.id(), file.contentType(),
                file.sizeBytes(), source, actor == null ? null : actor.userId(), ActorResolver.currentDisplayName());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "EXTERNAL_REPORT_ADDED", "ExternalReport", id,
                r.patientId(), source);
        log.info("External report added id={} source={} category={}", id, source, category);
        return find(scope.tenantId(), id);
    }

    private Report find(UUID tenantId, UUID id) {
        List<Report> rows = jdbc.query("SELECT * FROM external_diagnostic_reports WHERE id = ? AND tenant_id = ?", this::row, id, tenantId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("EXTERNAL_REPORT_NOT_FOUND", "The report was not found.");
        }
        return rows.get(0);
    }

    private UUID currentTenant() {
        return scopes.hospitalScope().tenantId();
    }

    /** The consultation must be this patient's (treatment-service decides). */
    @SuppressWarnings("unchecked")
    private void requireEncounterOfPatient(Scope scope, UUID encounterId, UUID patientId) {
        InternalServiceClient c = client.getIfAvailable();
        if (c == null) {
            throw new BusinessRuleException("ENCOUNTER_CHECK_UNAVAILABLE", "The consultation could not be checked. Please try again.");
        }
        Map<String, Object> body = c.getOptional("treatment-service", "/api/v1/treatments/encounters/" + encounterId, scope.tenantId(),
                        scope.hospitalId(), new ParameterizedTypeReference<Map<String, Object>>() { })
                .orElseThrow(() -> new BusinessRuleException("ENCOUNTER_NOT_FOUND", "The selected consultation was not found."));
        Object data = body.getOrDefault("data", body);
        Object encounter = data instanceof Map<?, ?> m ? m.get("encounter") : null;
        Object owner = encounter instanceof Map<?, ?> e ? e.get("patientId") : null;
        if (owner == null || !patientId.toString().equals(owner.toString())) {
            throw new BusinessRuleException("ENCOUNTER_OTHER_PATIENT", "The selected consultation belongs to another patient.");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private Report row(ResultSet rs, int i) throws SQLException {
        java.sql.Timestamp reviewed = rs.getTimestamp("last_reviewed_at");
        java.sql.Date date = rs.getDate("report_date");
        return new Report((UUID) rs.getObject("id"), (UUID) rs.getObject("patient_id"), rs.getString("category"), rs.getString("title"),
                rs.getString("investigation_type"), rs.getString("diagnostic_center"), date == null ? null : date.toLocalDate(),
                rs.getString("ordering_doctor"), rs.getString("notes"), (UUID) rs.getObject("file_id"), rs.getString("content_type"),
                (Long) rs.getObject("size_bytes"), rs.getString("source"), rs.getString("status"), rs.getString("uploaded_by_name"),
                rs.getTimestamp("created_at").toInstant(), reviewed == null ? null : reviewed.toInstant(),
                rs.getString("last_reviewed_by_name"), rs.getString("error_reason"), LABEL);
    }

    private Review reviewRow(ResultSet rs, int i) throws SQLException {
        return new Review((UUID) rs.getObject("id"), (UUID) rs.getObject("report_id"), rs.getString("reviewer_name"), rs.getString("note"),
                (UUID) rs.getObject("encounter_id"), rs.getTimestamp("created_at").toInstant());
    }
}
