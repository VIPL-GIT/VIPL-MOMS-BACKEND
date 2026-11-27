package com.tattvamedha.moms.appointment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.appointment.entity.enums.ExceptionType;

/** A date on which a doctor is fully or partly unavailable (leave, holiday, block). */
@Getter
@Setter
@Entity
@Table(name = "schedule_exceptions")
public class ScheduleException extends HospitalScopedEntity {

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private UUID doctorId;

    @Column(name = "exception_date", nullable = false)
    private LocalDate exceptionDate;

    @Column(name = "full_day", nullable = false)
    private boolean fullDay = true;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "exception_type", nullable = false)
    private ExceptionType exceptionType;

    @Column(name = "reason", length = 300)
    private String reason;

    @Column(name = "active", nullable = false)
    private boolean active = true;
}
