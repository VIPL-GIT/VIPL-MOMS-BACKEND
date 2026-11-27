package com.tattvamedha.moms.auth.mapper;

import com.tattvamedha.moms.auth.dto.response.PermissionResponse;
import com.tattvamedha.moms.auth.entity.Permission;
import org.springframework.stereotype.Component;

/** Maps Permission entities to safe response DTOs. */
@Component
public class PermissionMapper {
    public PermissionResponse toResponse(Permission entity) {
        return new PermissionResponse(
                entity.getId(),
                entity.getCode(),
                entity.getModuleCode(),
                entity.getResourceCode(),
                entity.getActionCode(),
                entity.getDescription(),
                entity.getStatus());
    }
}
