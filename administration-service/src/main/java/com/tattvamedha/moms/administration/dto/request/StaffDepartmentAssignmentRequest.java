package com.tattvamedha.moms.administration.dto.request;
import jakarta.validation.constraints.*; import java.time.LocalDate; import java.util.UUID;
public record StaffDepartmentAssignmentRequest(@NotNull UUID hospitalId,@NotBlank @Size(max=220) String hospitalName,@NotNull UUID departmentId,@NotBlank @Size(max=220) String departmentName,@Size(max=140) String roleTitle,@NotNull LocalDate startDate,LocalDate endDate,boolean primaryAssignment) {}
