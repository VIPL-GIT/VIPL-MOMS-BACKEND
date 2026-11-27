package com.tattvamedha.moms.administration.dto.request;
import jakarta.validation.constraints.*; import java.time.*; import java.util.UUID;
public record ShiftAssignmentRequest(@NotNull UUID hospitalId,@NotBlank @Size(max=220) String hospitalName,UUID departmentId,@Size(max=220) String departmentName,@NotBlank @Size(max=120) String shiftName,@NotNull DayOfWeek dayOfWeek,@NotNull LocalTime startTime,@NotNull LocalTime endTime,@NotNull LocalDate effectiveFrom,LocalDate effectiveTo) {}
