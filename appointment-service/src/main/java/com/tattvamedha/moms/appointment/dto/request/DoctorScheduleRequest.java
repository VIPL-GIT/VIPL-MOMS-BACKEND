package com.tattvamedha.moms.appointment.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.appointment.entity.enums.Weekday;

/** Create / update payload for Doctor schedule. Scope (tenant, hospital) is never accepted from the client. */
public record DoctorScheduleRequest(
        @NotNull(message = "Doctor is required") UUID doctorId,
        @NotNull(message = "Department is required") UUID departmentId,
        @NotNull(message = "Day of week is required") Weekday dayOfWeek,
        @NotNull(message = "Start time is required") LocalTime startTime,
        @NotNull(message = "End time is required") LocalTime endTime,
        @NotNull(message = "Slot minutes is required") @Min(value = 5, message = "Slot minutes must be at least 5") @Max(value = 240, message = "Slot minutes must be at most 240") Integer slotMinutes,
        @NotNull(message = "Max patients per slot is required") @Min(value = 1, message = "Max patients per slot must be at least 1") @Max(value = 50, message = "Max patients per slot must be at most 50") Integer maxPatientsPerSlot,
        UUID consultationServiceId,
        @NotNull(message = "Valid from is required") LocalDate validFrom,
        LocalDate validTo,
        @Size(max = 150, message = "Location must be at most 150 characters") String location,
        /** Consultation room from Hospital → Facilities. Required for new schedules in the portal. */
        UUID roomId) {
}
