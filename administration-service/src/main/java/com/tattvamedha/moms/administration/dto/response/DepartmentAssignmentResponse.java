package com.tattvamedha.moms.administration.dto.response;
import java.time.*; import java.util.UUID;
public record DepartmentAssignmentResponse(UUID id,UUID hospitalId,String hospitalName,UUID departmentId,String departmentName,String roleTitle,LocalDate startDate,LocalDate endDate,boolean primaryAssignment,boolean active,Instant createdAt) {}
