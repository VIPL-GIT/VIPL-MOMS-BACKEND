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
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.entity.enums.Weekday;

/** Recurring weekly OPD availability of a doctor in a department. */
@Getter
@Setter
@Entity
@Table(name = "doctor_schedules")
public class DoctorSchedule extends HospitalScopedEntity {

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "department_id", nullable = false)
    private UUID departmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false)
    private Weekday dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "slot_minutes", nullable = false)
    private Integer slotMinutes;

    @Column(name = "max_patients_per_slot", nullable = false)
    private Integer maxPatientsPerSlot = 1;

    @Column(name = "consultation_service_id")
    private UUID consultationServiceId;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "location", length = 150)
    private String location;

    /** Consultation room in the hospital facility register (hospital-service). */
    @Column(name = "room_id")
    private UUID roomId;

    /** Readable location of the room (Campus › Building › Floor › Room), copied when the schedule is saved. */
    @Column(name = "location_label", length = 600)
    private String locationLabel;

    /** How many doctors may use the room at the same time (the room's maximum occupancy; 1 = exclusive). */
    @Column(name = "room_capacity", nullable = false)
    private int roomCapacity = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ScheduleStatus status = ScheduleStatus.ACTIVE;
}
