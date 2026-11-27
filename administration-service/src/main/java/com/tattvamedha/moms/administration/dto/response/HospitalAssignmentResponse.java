package com.tattvamedha.moms.administration.dto.response;
import java.time.*; import java.util.UUID;
public record HospitalAssignmentResponse(UUID id,UUID hospitalId,String hospitalName,String assignmentRole,String designation,LocalDate startDate,LocalDate endDate,boolean primaryAssignment,boolean active,Instant createdAt) {}
