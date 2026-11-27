package com.tattvamedha.moms.administration.dto.request;
import jakarta.validation.constraints.*; import java.time.LocalDate; import java.util.UUID;
public record StaffHospitalAssignmentRequest(@NotNull UUID hospitalId,@NotBlank @Size(max=220) String hospitalName,@Size(max=120) String assignmentRole,@Size(max=120) String designation,@NotNull LocalDate startDate,LocalDate endDate,boolean primaryAssignment) {}
