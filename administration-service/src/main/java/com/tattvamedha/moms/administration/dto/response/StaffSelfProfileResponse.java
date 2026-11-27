package com.tattvamedha.moms.administration.dto.response;

import com.tattvamedha.moms.administration.entity.enums.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record StaffSelfProfileResponse(
        UUID staffId, UUID personId, UUID tenantId, String employeeCode,
        String firstName, String middleName, String lastName, String displayName,
        LocalDate dateOfBirth, Gender gender, BloodGroup bloodGroup,
        String workEmail, String mobile, String personalEmail, String alternateMobile,
        String addressLine1, String addressLine2, String city, String state, String postalCode, String country,
        StaffType staffType, EmploymentType employmentType, String designation, String jobTitle,
        LocalDate joiningDate, StaffStatus status,
        UUID primaryHospitalId, String primaryHospitalName,
        UUID primaryDepartmentId, String primaryDepartmentName,
        List<EmergencyContactResponse> emergencyContacts,
        boolean loginContactsManagedByAuth, Instant updatedAt) { }
