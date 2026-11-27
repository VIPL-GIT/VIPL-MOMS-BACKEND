package com.tattvamedha.moms.appointment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.appointment.entity.enums.ExceptionType;

/** API representation of Schedule exception. */
public record ScheduleExceptionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID doctorId,
        LocalDate exceptionDate,
        boolean fullDay,
        LocalTime startTime,
        LocalTime endTime,
        ExceptionType exceptionType,
        String reason,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
