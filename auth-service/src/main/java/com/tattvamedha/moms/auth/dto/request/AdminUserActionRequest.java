package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public record AdminUserActionRequest(@NotBlank String reason, Instant suspendedUntil,
                                     boolean revokeAllSessions) { }
