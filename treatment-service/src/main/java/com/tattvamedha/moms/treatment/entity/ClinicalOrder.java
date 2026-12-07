package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;

/** An order placed in an encounter and fulfilled by a diagnostic or procedural department. */
@Getter
@Setter
@Entity
@Table(name = "clinical_orders")
public class ClinicalOrder extends HospitalScopedEntity {

    @Column(name = "order_number", nullable = false, updatable = false, length = 30)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id", nullable = false, updatable = false)
    private Encounter encounter;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, updatable = false)
    private OrderType orderType;

    @Column(name = "service_id", nullable = false, updatable = false)
    private UUID serviceId;

    @Column(name = "service_code", length = 40)
    private String serviceCode;

    @Column(name = "service_name", nullable = false, length = 200)
    private String serviceName;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private OrderPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status = OrderStatus.ORDERED;

    @Column(name = "clinical_notes", length = 1000)
    private String clinicalNotes;

    @Column(name = "ordered_by", nullable = false)
    private UUID orderedBy;

    @Column(name = "ordered_at", nullable = false)
    private Instant orderedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** Set when the order is a component of a diagnostic package ordered together (Phase 21). */
    @Column(name = "package_order_id", updatable = false)
    private UUID packageOrderId;

    @Column(name = "result_summary", length = 1000)
    private String resultSummary;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** Phase 25: the admission problem this investigation is for. */
    @Column(name = "problem_id")
    private UUID problemId;

    @Column(name = "ordered_by_name", length = 200)
    private String orderedByName;

    /** Phase 25: why a possible repeat of the same test was ordered anyway. */
    @Column(name = "duplicate_reason", length = 500)
    private String duplicateReason;

    /** The performing department's own step (laboratory / radiology), as it last reported it. */
    @Column(name = "department_status", length = 40)
    private String departmentStatus;

    @Column(name = "department_status_at")
    private Instant departmentStatusAt;

    /** The ward round in which the doctor placed this order (same id as on the round note). */
    @Column(name = "round_session_id")
    private UUID roundSessionId;
}
