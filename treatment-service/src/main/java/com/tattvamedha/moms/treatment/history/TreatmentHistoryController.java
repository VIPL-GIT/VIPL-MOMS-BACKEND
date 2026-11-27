package com.tattvamedha.moms.treatment.history;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.history.HistoryEvent;
import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.common.history.HistorySources;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Clinical history read APIs of treatment-service.
 *
 * <ul>
 *   <li>Doctor clinical activity: events and counts for one clinician in the current hospital. Allowed with
 *       {@code doctor.activity.view} or for one's own activity. Patient names are included only when the caller may
 *       read clinical records ({@code treatment.read}); otherwise the activity is shown without patient identity.</li>
 *   <li>Active medications of a patient (current hospital).</li>
 * </ul>
 */
@RestController
public class TreatmentHistoryController {

    private static final Logger log = LoggerFactory.getLogger(TreatmentHistoryController.class);

    private final TreatmentHistorySource source;
    private final ScopeResolver scopes;
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditPublisher audit;

    public TreatmentHistoryController(TreatmentHistorySource source, ScopeResolver scopes, NamedParameterJdbcTemplate jdbc,
                                      AuditPublisher audit) {
        this.source = source;
        this.scopes = scopes;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @GetMapping("/api/v1/treatments/doctors/{staffId}/activity")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ApiResponse<HistoryPage> activity(@PathVariable UUID staffId,
                                             @RequestParam(required = false) String cursor,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to,
                                             @RequestParam(required = false) String categories,
                                             @RequestParam(defaultValue = "20") int size) {
        Scope scope = requireActivityAccess(staffId);
        HistoryPage page = source.events(HistorySources.query(scope.tenantId(), List.of(), List.of(scope.hospitalId()), staffId,
                cursor, start(from), end(to), categories, null, false, size));
        boolean clinical = holds("treatment.read");
        if (!clinical) {
            page = new HistoryPage(page.events().stream().map(TreatmentHistoryController::withoutPatient).toList(),
                    page.nextCursor(), page.unavailable());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "DOCTOR_ACTIVITY_VIEWED",
                "Staff", staffId, null, clinical ? "with patient names" : "without patient identity");
        return ApiResponse.ok(page);
    }

    @GetMapping("/api/v1/treatments/doctors/{staffId}/activity-summary")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, Object>> activitySummary(@PathVariable UUID staffId,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
                                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        Scope scope = requireActivityAccess(staffId);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("t", scope.tenantId()).addValue("h", scope.hospitalId())
                .addValue("d", staffId)
                .addValue("from", java.sql.Timestamp.from(start(from) == null ? Instant.EPOCH : start(from)))
                .addValue("to", java.sql.Timestamp.from(end(to) == null ? Instant.parse("9999-01-01T00:00:00Z") : end(to)));
        // One round trip; every count uses an index on (tenant, hospital, actor) and the date range.
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT
                  (SELECT count(*) FROM encounters e WHERE e.tenant_id = :t AND e.hospital_id = :h AND e.doctor_id = :d
                     AND e.started_at >= :from AND e.started_at < :to AND e.status <> 'CANCELLED') AS encounters,
                  (SELECT count(*) FROM encounters e WHERE e.tenant_id = :t AND e.hospital_id = :h AND e.doctor_id = :d
                     AND e.started_at >= :from AND e.started_at < :to AND e.status = 'COMPLETED') AS completed_encounters,
                  (SELECT count(*) FROM encounters e WHERE e.tenant_id = :t AND e.hospital_id = :h AND e.doctor_id = :d
                     AND e.started_at >= :from AND e.started_at < :to AND e.follow_up_date IS NOT NULL) AS follow_ups_advised,
                  (SELECT count(*) FROM diagnoses x JOIN encounters e ON e.id = x.encounter_id WHERE e.tenant_id = :t
                     AND e.hospital_id = :h AND e.doctor_id = :d AND x.created_at >= :from AND x.created_at < :to
                     AND x.status <> 'ENTERED_IN_ERROR') AS diagnoses,
                  (SELECT count(*) FROM prescriptions x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.prescriber_id = :d
                     AND x.issued_at >= :from AND x.issued_at < :to AND x.status <> 'CANCELLED') AS prescriptions,
                  (SELECT count(*) FROM clinical_orders x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.ordered_by = :d
                     AND x.ordered_at >= :from AND x.ordered_at < :to AND x.status <> 'CANCELLED' AND x.order_type = 'LAB') AS lab_orders,
                  (SELECT count(*) FROM clinical_orders x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.ordered_by = :d
                     AND x.ordered_at >= :from AND x.ordered_at < :to AND x.status <> 'CANCELLED' AND x.order_type = 'RADIOLOGY') AS imaging_orders,
                  (SELECT count(*) FROM clinical_orders x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.ordered_by = :d
                     AND x.ordered_at >= :from AND x.ordered_at < :to AND x.status <> 'CANCELLED'
                     AND x.order_type NOT IN ('LAB', 'RADIOLOGY')) AS other_orders,
                  (SELECT count(*) FROM referrals x JOIN encounters e ON e.id = x.encounter_id WHERE e.tenant_id = :t
                     AND e.hospital_id = :h AND e.doctor_id = :d AND x.created_at >= :from AND x.created_at < :to) AS referrals,
                  (SELECT count(*) FROM surgery_bookings x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.surgeon_id = :d
                     AND x.status = 'COMPLETED' AND COALESCE(x.actual_end, x.scheduled_start) >= :from
                     AND COALESCE(x.actual_end, x.scheduled_start) < :to) AS surgeries_as_surgeon,
                  (SELECT count(*) FROM surgery_bookings x WHERE x.tenant_id = :t AND x.hospital_id = :h AND x.anaesthetist_id = :d
                     AND x.status = 'COMPLETED' AND COALESCE(x.actual_end, x.scheduled_start) >= :from
                     AND COALESCE(x.actual_end, x.scheduled_start) < :to) AS surgeries_as_anaesthetist,
                  (SELECT count(*) FROM encounter_note_revisions n JOIN encounters e ON e.id = n.encounter_id
                     WHERE e.tenant_id = :t AND e.hospital_id = :h AND e.doctor_id = :d AND n.amendment
                     AND n.created_at >= :from AND n.created_at < :to) AS note_amendments
                """, p);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("staffId", staffId);
        out.put("hospitalId", scope.hospitalId());
        out.put("from", from);
        out.put("to", to);
        counts.forEach((k, v) -> out.put(camel(k), ((Number) v).longValue()));
        return ApiResponse.ok(out);
    }

    /**
     * Medicines a patient is currently taking according to this hospital's prescriptions: issued (not cancelled)
     * and, when a duration was given, still within it. Prescriptions without a duration are shown for 30 days.
     */
    @GetMapping("/api/v1/treatments/patients/{patientId}/active-medications")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'internal.service')")
    public ApiResponse<List<Map<String, Object>>> activeMedications(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(jdbc.query("""
                SELECT i.id, p.id AS prescription_id, p.prescription_number, p.encounter_id, p.prescriber_name, p.issued_at,
                       i.medicine_name, i.generic_name, i.strength, i.dose, i.route, i.frequency, i.duration_days, i.instructions,
                       p.issued_at + make_interval(days => COALESCE(i.duration_days, 30)) AS until
                FROM prescriptions p JOIN prescription_items i ON i.prescription_id = p.id
                WHERE p.tenant_id = :t AND p.hospital_id = :h AND p.patient_id = :p AND p.status <> 'CANCELLED'
                  AND p.issued_at + make_interval(days => COALESCE(i.duration_days, 30)) > now()
                ORDER BY p.issued_at DESC, i.medicine_name
                LIMIT 100""", new MapSqlParameterSource().addValue("t", scope.tenantId()).addValue("h", scope.hospitalId())
                .addValue("p", patientId), (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            for (String c : List.of("id", "prescription_id", "prescription_number", "encounter_id", "prescriber_name",
                    "medicine_name", "generic_name", "strength", "dose", "route", "frequency", "duration_days", "instructions")) {
                m.put(camel(c), rs.getObject(c));
            }
            m.put("issuedAt", rs.getTimestamp("issued_at").toInstant());
            m.put("until", rs.getTimestamp("until").toInstant());
            return m;
        }));
    }

    private Scope requireActivityAccess(UUID staffId) {
        Scope scope = scopes.hospitalScope();
        boolean self = staffId.equals(scope.actor().staffId());
        if (!self && !holds("doctor.activity.view")) {
            log.warn("Doctor activity refused userId={} staffId={}", scope.actor().userId(), staffId);
            throw new MomsException(HttpStatus.FORBIDDEN, "ACCESS_DENIED",
                    "You do not have permission to view this clinician's activity.");
        }
        return scope;
    }

    private static boolean holds(String permission) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        for (GrantedAuthority a : auth.getAuthorities()) {
            if (permission.equals(a.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private static HistoryEvent withoutPatient(HistoryEvent e) {
        return new HistoryEvent(e.eventId(), e.eventKey(), e.eventType(), e.category(), null, null, e.hospitalId(),
                null, null, e.actorId(), e.actorName(), e.actorRole(), e.occurredAt(), e.recordedAt(), e.status(),
                e.sourceService(), e.entityType(), null, e.summary(), e.patientVisible());
    }

    private static Instant start(java.time.LocalDate d) {
        return d == null ? null : d.atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant();
    }

    private static Instant end(java.time.LocalDate d) {
        return d == null ? null : d.plusDays(1).atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant();
    }

    static String camel(String snake) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char ch : snake.toCharArray()) {
            if (ch == '_') {
                up = true;
            } else {
                b.append(up ? Character.toUpperCase(ch) : ch);
                up = false;
            }
        }
        return b.toString();
    }
}
