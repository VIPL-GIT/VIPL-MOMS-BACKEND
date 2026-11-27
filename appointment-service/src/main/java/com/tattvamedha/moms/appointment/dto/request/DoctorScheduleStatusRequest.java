package com.tattvamedha.moms.appointment.dto.request;

import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Doctor schedule with a mandatory reason trail. */
public record DoctorScheduleStatusRequest(
        @NotNull(message = "Status is required") ScheduleStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
