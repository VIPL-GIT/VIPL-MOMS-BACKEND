package com.tattvamedha.moms.appointment.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.appointment.entity.enums.ExceptionType;

/** Create / update payload for Schedule exception. Scope (tenant, hospital) is never accepted from the client. */
public record ScheduleExceptionRequest(
        @NotNull(message = "Doctor is required") UUID doctorId,
        @NotNull(message = "Exception date is required") LocalDate exceptionDate,
        Boolean fullDay,
        LocalTime startTime,
        LocalTime endTime,
        @NotNull(message = "Exception type is required") ExceptionType exceptionType,
        @Size(max = 300, message = "Reason must be at most 300 characters") String reason) {
}
