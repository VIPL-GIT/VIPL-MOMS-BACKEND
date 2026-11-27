package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record StaffAccessStateRequest(
        @NotNull UUID staffId,
        @NotNull UUID authUserId
) { }
