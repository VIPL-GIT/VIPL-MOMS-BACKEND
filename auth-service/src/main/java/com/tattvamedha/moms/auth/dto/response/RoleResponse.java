package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record RoleResponse(UUID id, String code, String name, String description, boolean systemDefined, RoleStatus status) { }
