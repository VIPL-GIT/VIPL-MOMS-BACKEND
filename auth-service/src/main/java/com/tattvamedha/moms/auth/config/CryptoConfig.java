package com.tattvamedha.moms.auth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders;
import com.tattvamedha.moms.common.security.jwt.PlatformJwtKeys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Token cryptography (security update, 6 Dec 2026).
 *
 * <ul>
 *   <li>User tokens and auth-service's own service tokens are signed RS256 with {@link JwtSigningKeys}; only this
 *       service holds the private key.</li>
 *   <li>The shared secret ({@code MOMS_JWT_SECRET}) now only verifies other services' service tokens, which may
 *       carry nothing but {@code internal.service}.</li>
 * </ul>
 */
@Configuration
public class CryptoConfig {
    private static final Logger log = LoggerFactory.getLogger(CryptoConfig.class);

    @Bean
    JwtSigningKeys jwtSigningKeys(@Value("${moms.security.jwt.private-key:}") String pem,
                                  @Value("${moms.security.jwt.private-key-file:~/.moms/keys/auth-jwt-signing.pem}") String file,
                                  @Value("${moms.security.jwt.previous-public-jwks:}") String previous,
                                  Environment env) {
        return JwtSigningKeys.load(pem, file, previous,
                env.getProperty("MOMS_ENVIRONMENT", env.getProperty("moms.environment", "local")));
    }

    @Bean
    JwtEncoder jwtEncoder(JwtSigningKeys keys) {
        log.info("Configuring RS256 JWT encoder keyId={}", keys.keyId());
        return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(keys.signingKey())));
    }

    /** auth-service verifies with its own public keys; it never fetches them from itself. */
    @Bean
    PlatformJwtKeys platformJwtKeys(JwtSigningKeys keys) {
        return new PlatformJwtKeys(keys.publicKeys().toString(), null, Duration.ofMinutes(1));
    }

    @Bean
    JwtDecoder jwtDecoder(AuthSecurityProperties properties, PlatformJwtKeys keys,
                          @Value("${moms.security.jwt.legacy-user-hs256:false}") boolean legacyUserHs256) {
        String secret = properties.getJwtSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new SecurityConfigurationException("MOMS_JWT_SECRET must contain at least 32 bytes");
        }
        return PlatformJwtDecoders.create(keys, secret, null, List.of("moms-platform", "auth-service"), legacyUserHs256);
    }
}
