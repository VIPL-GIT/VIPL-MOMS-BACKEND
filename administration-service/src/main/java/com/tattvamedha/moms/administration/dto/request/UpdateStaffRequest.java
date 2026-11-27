package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.*;
import jakarta.validation.constraints.*;
import java.time.LocalDate; import java.util.UUID;
public record UpdateStaffRequest(
 @NotBlank @Size(max=100) String firstName, @Size(max=100) String middleName,
 @NotBlank @Size(max=100) String lastName,
 @NotNull StaffType staffType, @NotNull EmploymentType employmentType,
 @Size(max=120) String designation, @Size(max=160) String jobTitle,
 @Email @Size(max=200) String workEmail, @Size(max=30) String mobile, @Size(max=30) String alternateMobile,
 @NotNull LocalDate joiningDate, LocalDate endDate,
 UUID reportingManagerStaffId, @Size(max=220) String reportingManagerDisplayName,
 @Size(max=1000) String notes) {}
