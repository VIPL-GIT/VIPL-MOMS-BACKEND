package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record PermissionResponse(UUID id, String code, String moduleCode, String resourceCode, String actionCode, String description, PermissionStatus status) { }
