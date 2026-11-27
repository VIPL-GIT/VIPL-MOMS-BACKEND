package com.tattvamedha.moms.administration.dto.response;
import com.tattvamedha.moms.administration.entity.enums.*;
import java.time.*; import java.util.UUID;
public record StaffResponse(
 UUID id,UUID tenantId,UUID personId,String employeeCode,
 String firstName,String middleName,String lastName,String displayName,
 LocalDate dateOfBirth,Gender gender,BloodGroup bloodGroup,
 StaffType staffType,EmploymentType employmentType,String designation,String jobTitle,
 String workEmail,String mobile,String personalEmail,String alternateMobile,
 String addressLine1,String addressLine2,String city,String state,String postalCode,String country,
 LocalDate joiningDate,LocalDate endDate,StaffStatus status,
 UUID reportingManagerStaffId,String reportingManagerDisplayName,
 UUID primaryHospitalId,String primaryHospitalName,UUID primaryDepartmentId,String primaryDepartmentName,
 String notes,Instant createdAt,Instant updatedAt,UUID photoFileId) {}
