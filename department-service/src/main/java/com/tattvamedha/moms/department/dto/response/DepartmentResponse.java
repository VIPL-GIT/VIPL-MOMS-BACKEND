package com.tattvamedha.moms.department.dto.response;

import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import java.time.Instant;
import java.util.UUID;

public record DepartmentResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID parentDepartmentId,
        String departmentCode,
        String departmentName,
        String shortName,
        DepartmentType departmentType,
        DepartmentStatus status,
        String description,
        String email,
        String phone,
        String costCenterCode,
        UUID headStaffId,
        String headStaffDisplayName,
        Instant createdAt,
        Instant updatedAt,
        UUID imageFileId
) {}
