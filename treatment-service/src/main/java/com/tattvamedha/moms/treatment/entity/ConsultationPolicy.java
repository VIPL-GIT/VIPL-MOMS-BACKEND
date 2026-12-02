package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Phase 25: how a hospital runs inpatient consultations. Response targets exist only if the hospital sets them. */
@Getter
@Setter
@Entity
@Table(name = "consultation_policies")
public class ConsultationPolicy extends HospitalScopedEntity {

    /** DIRECT: consultants order with their own professional permissions. RECOMMEND: they recommend; the attending orders. */
    @Column(name = "consultant_order_mode", nullable = false, length = 12)
    private String consultantOrderMode = "DIRECT";

    /** How long a consultant keeps access after completing the consultation (to review results they ordered). */
    @Column(name = "follow_up_access_hours", nullable = false)
    private int followUpAccessHours = 48;

    @Column(name = "routine_response_minutes")
    private Integer routineResponseMinutes;

    @Column(name = "urgent_response_minutes")
    private Integer urgentResponseMinutes;

    @Column(name = "stat_response_minutes")
    private Integer statResponseMinutes;

    /** A test ordered again on the same admission within this window asks for confirmation. */
    @Column(name = "duplicate_window_hours", nullable = false)
    private int duplicateWindowHours = 24;
}
