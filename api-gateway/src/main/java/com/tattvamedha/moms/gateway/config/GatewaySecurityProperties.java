package com.tattvamedha.moms.gateway.config;

import java.util.List;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * External API Gateway security configuration.
 *
 * <p>Values are loaded from the {@code moms.security} section in
 * {@code application.yml}. Public path entries use Spring path-pattern syntax,
 * for example {@code /api/v1/auth/first-login/**}.</p>
 */
@ConfigurationProperties(prefix = "moms.security")
public record GatewaySecurityProperties(
        String jwtSecret,
        List<String> publicPaths
) {

    public GatewaySecurityProperties {
        publicPaths = publicPaths == null
                ? List.of()
                : publicPaths.stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(path -> !path.isEmpty())
                        .distinct()
                        .toList();
    }
}
