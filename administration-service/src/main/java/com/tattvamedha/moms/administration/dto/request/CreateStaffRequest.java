package com.tattvamedha.moms.administration.dto.request;

import com.tattvamedha.moms.administration.entity.enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;

public record CreateStaffRequest(
 @NotNull UUID tenantId,
 UUID personId,
 @NotBlank @Size(max=60) String employeeCode,
 @NotBlank @Size(max=100) String firstName,
 @Size(max=100) String middleName,
 @NotBlank @Size(max=100) String lastName,
 @Past LocalDate dateOfBirth,
 Gender gender,
 BloodGroup bloodGroup,
 @NotNull StaffType staffType,
 @NotNull EmploymentType employmentType,
 @Size(max=120) String designation,
 @Size(max=160) String jobTitle,
 @Email @Size(max=200) String workEmail,
 @Email @Size(max=200) String personalEmail,
 @Size(max=30) String mobile,
 @Size(max=30) String alternateMobile,
 @Size(max=220) String addressLine1,
 @Size(max=220) String addressLine2,
 @Size(max=120) String city,
 @Size(max=120) String state,
 @Size(max=20) String postalCode,
 @Size(max=120) String country,
 @NotNull LocalDate joiningDate,
 LocalDate endDate,
 UUID reportingManagerStaffId,
 @Size(max=220) String reportingManagerDisplayName,
 UUID primaryHospitalId,
 @Size(max=220) String primaryHospitalName,
 UUID primaryDepartmentId,
 @Size(max=220) String primaryDepartmentName,
 @Valid EmergencyContactRequest emergencyContact,
 @Size(max=1000) String notes
) {}
