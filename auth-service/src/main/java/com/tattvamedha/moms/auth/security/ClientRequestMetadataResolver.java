package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/** Resolves IP and stable app-installation metadata without trusting arbitrary forwarded headers. */
@Component
public class ClientRequestMetadataResolver {
    private final AuthSecurityProperties properties;
    private final SecureHashService hashService;

    public ClientRequestMetadataResolver(
            AuthSecurityProperties properties,
            SecureHashService hashService) {
        this.properties = properties;
        this.hashService = hashService;
    }

    public ClientRequestMetadata resolve(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        if (properties.isTrustForwardedHeaders()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                ip = forwarded.split(",")[0].trim();
            }
        }

        // The installation header is the canonical privacy-friendly identifier.
        // The old header remains a migration fallback for Postman and older apps.
        String deviceIdentifier = firstNonBlank(
                request.getHeader(properties.getDeviceInstallationHeader()),
                request.getHeader(properties.getDeviceHeader()));
        String deviceHash = deviceIdentifier == null
                ? null
                : hashService.hash(deviceIdentifier);

        return new ClientRequestMetadata(
                ip,
                deviceIdentifier,
                deviceHash,
                request.getHeader("User-Agent"),
                MDC.get("correlationId"));
    }

    private String firstNonBlank(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return null;
    }
}
