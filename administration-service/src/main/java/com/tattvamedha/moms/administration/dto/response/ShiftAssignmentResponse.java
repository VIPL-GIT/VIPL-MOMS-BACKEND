package com.tattvamedha.moms.administration.dto.response;
import java.time.*; import java.util.UUID;
public record ShiftAssignmentResponse(UUID id,UUID hospitalId,String hospitalName,UUID departmentId,String departmentName,String shiftName,DayOfWeek dayOfWeek,LocalTime startTime,LocalTime endTime,LocalDate effectiveFrom,LocalDate effectiveTo,boolean active,Instant createdAt) {}
