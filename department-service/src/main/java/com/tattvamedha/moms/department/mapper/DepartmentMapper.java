package com.tattvamedha.moms.department.mapper;

import com.tattvamedha.moms.department.dto.response.DepartmentResponse;
import com.tattvamedha.moms.department.entity.Department;
import org.springframework.stereotype.Component;

@Component
public class DepartmentMapper {
    public DepartmentResponse department(Department department) {
        return new DepartmentResponse(
                department.getId(),
                department.getTenantId(),
                department.getHospitalId(),
                department.getParentDepartmentId(),
                department.getDepartmentCode(),
                department.getDepartmentName(),
                department.getShortName(),
                department.getDepartmentType(),
                department.getStatus(),
                department.getDescription(),
                department.getEmail(),
                department.getPhone(),
                department.getCostCenterCode(),
                department.getHeadStaffId(),
                department.getHeadStaffDisplayName(),
                department.getCreatedAt(),
                department.getUpdatedAt(),
                department.getImageFileId()
        );
    }
}
