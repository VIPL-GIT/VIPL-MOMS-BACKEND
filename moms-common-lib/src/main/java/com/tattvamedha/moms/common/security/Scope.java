package com.tattvamedha.moms.common.security;

import java.util.UUID;

/** A verified tenant + hospital boundary for the current request. */
public record Scope(UUID tenantId, UUID hospitalId, CurrentActor actor) {
}
