package com.tattvamedha.moms.auth.security;

/** Trusted request metadata resolved by the server. */
public record ClientRequestMetadata(
        String ipAddress,
        String deviceIdentifier,
        String deviceHash,
        String userAgent,
        String correlationId) { }
