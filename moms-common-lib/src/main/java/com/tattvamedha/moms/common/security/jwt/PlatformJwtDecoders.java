package com.tattvamedha.moms.common.security.jwt;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * The one way MOMS services verify bearer tokens (security update, 6 Dec 2026).
 *
 * <ul>
 *   <li><b>User tokens</b> (and auth-service's own service tokens) are RS256, signed only by auth-service with its
 *       private key and verified here with its public keys ({@link PlatformJwtKeys}). A service that is compromised
 *       holds no key that can create a user token.</li>
 *   <li><b>Service tokens</b> minted by other services stay HS256 with the shared service key, but are accepted only
 *       as {@code tokenType=SERVICE} carrying nothing but {@code internal.service}. A token signed with the shared key
 *       that claims a user, a role or any other permission is refused.</li>
 *   <li>{@code legacyUserHs256} accepts old HS256 user tokens; it exists for automated tests and a planned
 *       cut-over only and must stay off in real use.</li>
 * </ul>
 * Issuer, audience and time are checked for every token.
 */
public final class PlatformJwtDecoders {

    public static final String SERVICE_AUTHORITY = "internal.service";
    private static final Set<String> SHARED_KEY_AUTHORITIES = Set.of(SERVICE_AUTHORITY);

    private PlatformJwtDecoders() {
    }

    public static NimbusJwtDecoder create(PlatformJwtKeys keys, String sharedServiceSecret, String issuer, String audience,
                                          boolean legacyUserHs256) {
        return create(keys, sharedServiceSecret, issuer, List.of(audience), legacyUserHs256);
    }

    /**
     * @param issuer    required issuer, or null to keep a service's earlier behaviour of not checking it
     * @param audiences the token must name at least one of these
     */
    public static NimbusJwtDecoder create(PlatformJwtKeys keys, String sharedServiceSecret, String issuer,
                                          Collection<String> audiences, boolean legacyUserHs256) {
        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(keySelector(keys, sharedServiceSecret));
        // Spring's validators below check time, issuer and audience; Nimbus only verifies the signature.
        processor.setJWTClaimsSetVerifier((claims, context) -> {
        });
        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(validator(issuer, audiences, legacyUserHs256));
        return decoder;
    }

    static JWSKeySelector<SecurityContext> keySelector(PlatformJwtKeys keys, String sharedServiceSecret) {
        JWSVerificationKeySelector<SecurityContext> rsa = new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys);
        List<Key> shared = sharedServiceSecret == null || sharedServiceSecret.getBytes(StandardCharsets.UTF_8).length < 32
                ? List.of()
                : List.of(new SecretKeySpec(sharedServiceSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return (header, context) -> {
            if (JWSAlgorithm.RS256.equals(header.getAlgorithm())) {
                return rsa.selectJWSKeys(header, context);
            }
            if (JWSAlgorithm.HS256.equals(header.getAlgorithm())) {
                return shared;
            }
            return List.of(); // any other algorithm (including "none") is refused
        };
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer, Collection<String> audiences, boolean legacyUserHs256) {
        OAuth2TokenValidator<Jwt> audienceCheck = jwt -> jwt.getAudience() != null && jwt.getAudience().stream().anyMatch(audiences::contains)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Required audience is missing", null));
        return new DelegatingOAuth2TokenValidator<>(
                issuer == null ? JwtValidators.createDefault() : JwtValidators.createDefaultWithIssuer(issuer), audienceCheck,
                sharedKeyPolicy(legacyUserHs256));
    }

    /** Tokens signed with the shared key may only be service tokens with the internal authority. */
    public static OAuth2TokenValidator<Jwt> sharedKeyPolicy(boolean legacyUserHs256) {
        return jwt -> {
            Object alg = jwt.getHeaders().get("alg");
            if (!"HS256".equals(String.valueOf(alg)) || legacyUserHs256) {
                return OAuth2TokenValidatorResult.success();
            }
            boolean service = "SERVICE".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("tokenType")));
            Object authorities = jwt.getClaims().get("authorities");
            boolean onlyInternal = authorities instanceof Collection<?> c && !c.isEmpty()
                    && c.stream().allMatch(a -> SHARED_KEY_AUTHORITIES.contains(String.valueOf(a)));
            return service && onlyInternal
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token",
                    "This token type must be signed by the sign-in service", null));
        };
    }
}
