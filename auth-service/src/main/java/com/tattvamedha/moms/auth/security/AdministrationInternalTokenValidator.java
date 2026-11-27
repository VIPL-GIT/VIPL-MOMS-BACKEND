package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.exception.AuthenticationFailedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Validates the dedicated Administration Service credential.
 *
 * <p>The provisioning endpoints are not public registration endpoints. They
 * are permitAll only at Spring Security routing level so that a non-JWT
 * service credential can be validated here without the resource-server
 * filter trying to decode it as an end-user JWT.</p>
 */
@Component
public class AdministrationInternalTokenValidator {

    private final byte[] expected;

    public AdministrationInternalTokenValidator(
            @Value("${moms.services.administration.internal-token:}") String token) {
        String normalized = token == null ? "" : token.trim();
        if (normalized.isBlank()) {
            throw new IllegalStateException(
                    "moms.services.administration.internal-token must be configured");
        }
        this.expected = normalized.getBytes(StandardCharsets.UTF_8);
    }

    public void validate(String supplied) {
        byte[] actual = supplied == null
                ? new byte[0]
                : supplied.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new AuthenticationFailedException(
                    "Invalid Administration Service credential");
        }
    }
}
