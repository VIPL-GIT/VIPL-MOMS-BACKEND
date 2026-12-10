package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.telemedicine.entity.enums.Specialty;
import jakarta.persistence.*;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A hub specialist on telemedicine duty: specialty, weekday (or every day) and hours. */
@Getter
@Setter
@Entity
@Table(name = "tele_roster_entries")
public class TeleRosterEntry extends HospitalScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "specialty", nullable = false)
    private Specialty specialty;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week")
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    public boolean onDutyAt(DayOfWeek day, LocalTime time) {
        return active && (dayOfWeek == null || dayOfWeek == day) && !time.isBefore(startTime) && time.isBefore(endTime);
    }
}
