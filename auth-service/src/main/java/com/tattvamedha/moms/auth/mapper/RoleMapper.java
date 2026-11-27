package com.tattvamedha.moms.auth.mapper;

import com.tattvamedha.moms.auth.dto.response.RoleResponse;
import com.tattvamedha.moms.auth.entity.Role;
import org.springframework.stereotype.Component;

/** Maps Role entities to safe response DTOs. */
@Component
public class RoleMapper {
    public RoleResponse toResponse(Role entity) {
        return new RoleResponse(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.isSystemDefined(),
                entity.getStatus());
    }
}
