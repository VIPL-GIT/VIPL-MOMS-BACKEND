package com.tattvamedha.moms.appointment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.entity.enums.Weekday;

/** API representation of Doctor schedule. */
public record DoctorScheduleResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID doctorId,
        String doctorName,
        UUID departmentId,
        Weekday dayOfWeek,
        LocalTime startTime,
        LocalTime endTime,
        Integer slotMinutes,
        Integer maxPatientsPerSlot,
        UUID consultationServiceId,
        LocalDate validFrom,
        LocalDate validTo,
        String location,
        ScheduleStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID roomId,
        String locationLabel,
        int roomCapacity) {
}
