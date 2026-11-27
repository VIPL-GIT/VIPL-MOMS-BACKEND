package com.tattvamedha.moms.common.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.core.env.Environment;

/**
 * Startup guard for the JWT signing secret, active in every service that includes moms-common-lib (independently of
 * {@code moms.platform.enabled}). See {@link #verify}.
 */
@AutoConfiguration
public class JwtSecretGuard {

    public JwtSecretGuard(Environment environment) {
        verify(environment);
    }

    static final String DEV_DEFAULT = "MOMS-Development-Secret-Key-Must-Be-At-Least-32-Bytes";
    private static final java.util.Set<String> NON_PRODUCTION = java.util.Set.of("local", "dev", "development", "test", "ci");

    /**
     * Refuses to start outside local/dev/test environments with the publicly known development signing key or a key
     * shorter than 256 bits. HS256 tokens are only as strong as this secret: a known secret lets anyone mint tokens.
     */
    static void verify(org.springframework.core.env.Environment env) {
        String secret = env.getProperty("moms.security.jwt-secret");
        String environment = env.getProperty("MOMS_ENVIRONMENT", env.getProperty("moms.environment", "local")).trim().toLowerCase();
        boolean nonProduction = NON_PRODUCTION.contains(environment);
        if (secret == null || secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT signing secret is missing or shorter than 32 bytes. Set MOMS_JWT_SECRET (or JWT_SECRET).");
        }
        if (DEV_DEFAULT.equals(secret)) {
            if (!nonProduction) {
                throw new IllegalStateException("The built-in development JWT secret cannot be used when MOMS_ENVIRONMENT="
                        + environment + ". Set MOMS_JWT_SECRET (or JWT_SECRET) to a random value of at least 32 bytes.");
            }
            org.slf4j.LoggerFactory.getLogger(JwtSecretGuard.class)
                    .warn("Using the built-in development JWT secret (MOMS_ENVIRONMENT={}). Never use this outside local development.", environment);
        }
    }
}
