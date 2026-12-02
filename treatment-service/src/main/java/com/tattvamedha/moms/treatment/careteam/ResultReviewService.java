package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.CareTeamClient.Access;
import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.repository.ClinicalOrderRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 25: investigations of an admission from every doctor in one list (ordered by, for which problem, status,
 * result), and acknowledgment: the responsible doctor records that they reviewed a result. Opening a result is not an
 * acknowledgment. Who should acknowledge: the doctor who ordered it, and the attending doctor.
 */
@Service
@RequiredArgsConstructor
public class ResultReviewService {

    public static final String ACKNOWLEDGE = "treatment.result.acknowledge";

    private final ClinicalOrderRepository orders;
    private final InpatientAccess access;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final JdbcTemplate jdbc;

    public record Acknowledgment(UUID staffId, String name, Instant at, String note) {
    }

    public record Investigation(UUID orderId, String orderNumber, String orderType, String serviceName, String priority, String status,
                                UUID orderedBy, String orderedByName, String orderingDepartment, Instant orderedAt, Instant completedAt,
                                String resultSummary, UUID problemId, String problem, String duplicateReason, UUID encounterId,
                                List<Acknowledgment> acknowledgments, boolean awaitingMyAcknowledgment) {
    }

    @Transactional(readOnly = true)
    public List<Investigation> forAdmission(UUID admissionId, String type, UUID orderedBy, boolean awaitingMine) {
        Scope scope = scopes.hospitalScope();
        Access a = access.requireRead(scope, admissionId);
        UUID me = scope.actor().staffId();
        boolean attending = me != null && me.equals(a.attendingDoctorId());
        List<Object> args = new ArrayList<>(List.of(scope.tenantId(), scope.hospitalId(), admissionId));
        StringBuilder sql = new StringBuilder("""
                SELECT o.id, o.order_number, o.order_type, o.service_name, o.priority, o.status, o.ordered_by,
                       coalesce(o.ordered_by_name, e.doctor_name), e.department_name, o.ordered_at, o.completed_at, o.result_summary,
                       o.problem_id, p.description, o.duplicate_reason, e.id
                FROM clinical_orders o JOIN encounters e ON e.id = o.encounter_id
                LEFT JOIN admission_problems p ON p.id = o.problem_id
                WHERE o.tenant_id = ? AND o.hospital_id = ? AND e.admission_id = ?""");
        if (type != null && !type.isBlank()) {
            sql.append(" AND o.order_type = ?");
            args.add(type);
        }
        if (orderedBy != null) {
            sql.append(" AND o.ordered_by = ?");
            args.add(orderedBy);
        }
        sql.append(" ORDER BY o.ordered_at DESC LIMIT 500");
        Map<UUID, List<Acknowledgment>> acks = new LinkedHashMap<>();
        jdbc.query("""
                SELECT k.clinical_order_id, k.acknowledged_by, k.acknowledged_by_name, k.acknowledged_at, k.note
                FROM order_result_acknowledgments k WHERE k.tenant_id = ? AND k.hospital_id = ? AND k.admission_id = ?
                ORDER BY k.acknowledged_at""", rs -> {
            acks.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Acknowledgment(rs.getObject(2, UUID.class),
                    rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getString(5)));
        }, scope.tenantId(), scope.hospitalId(), admissionId);
        List<Investigation> out = jdbc.query(sql.toString(), (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Acknowledgment> k = acks.getOrDefault(id, List.of());
            UUID by = rs.getObject(7, UUID.class);
            boolean resulted = OrderStatus.COMPLETED.name().equals(rs.getString(6));
            boolean mine = me != null && (me.equals(by) || attending);
            boolean awaiting = resulted && mine && k.stream().noneMatch(x -> me.equals(x.staffId()));
            return new Investigation(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), by,
                    rs.getString(8), rs.getString(9), ts(rs.getTimestamp(10)), ts(rs.getTimestamp(11)), rs.getString(12),
                    rs.getObject(13, UUID.class), rs.getString(14), rs.getString(15), rs.getObject(16, UUID.class), k, awaiting);
        }, args.toArray());
        return awaitingMine ? out.stream().filter(Investigation::awaitingMyAcknowledgment).toList() : out;
    }

    @Transactional
    public Investigation acknowledge(UUID orderId, String note) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        if (actor.staffId() == null || !actor.has(ACKNOWLEDGE)) {
            throw new ScopeViolationException("ACCESS_DENIED", "Only a doctor can acknowledge results.");
        }
        ClinicalOrder o = orders.findByIdAndTenantIdAndHospitalId(orderId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Clinical order"));
        if (o.getStatus() != OrderStatus.COMPLETED) {
            throw new InvalidStateTransitionException("RESULT_NOT_AVAILABLE", "There is no released result to acknowledge yet.");
        }
        UUID admissionId = o.getEncounter().getAdmissionId();
        if (admissionId != null) {
            // Care team, including a consultant's follow-up window after completing the consultation.
            Access a = access.access(scope, admissionId);
            if (!a.member() && !actor.has(InpatientAccess.OVERRIDE) && !actor.staffId().equals(o.getOrderedBy())) {
                throw new ScopeViolationException("NOT_ON_CARE_TEAM", "Only the patient's care team can acknowledge this result.");
            }
        } else if (!actor.staffId().equals(o.getOrderedBy()) && !actor.staffId().equals(o.getEncounter().getDoctorId())
                && !actor.has(InpatientAccess.OVERRIDE)) {
            throw new ScopeViolationException("NOT_TREATING_CLINICIAN", "Only the ordering or treating doctor can acknowledge this result.");
        }
        try {
            jdbc.update("""
                    INSERT INTO order_result_acknowledgments (id, tenant_id, hospital_id, clinical_order_id, patient_id, admission_id,
                                                              acknowledged_by, acknowledged_by_name, acknowledged_at, note)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, now(), ?)""", UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), o.getId(),
                    o.getPatientId(), admissionId, actor.staffId(), ActorResolver.currentDisplayName(),
                    note == null || note.isBlank() ? null : note.trim().length() > 1000 ? note.trim().substring(0, 1000) : note.trim());
        } catch (DuplicateKeyException e) {
            throw new DuplicateResourceException("RESULT_ALREADY_ACKNOWLEDGED", "You have already acknowledged this result.");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "RESULT_ACKNOWLEDGED", "ClinicalOrder",
                o.getId(), o.getPatientId(), o.getOrderNumber());
        if (admissionId == null) {
            return null;
        }
        return forAdmission(admissionId, null, null, false).stream().filter(i -> i.orderId().equals(orderId)).findFirst().orElse(null);
    }

    private static Instant ts(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
