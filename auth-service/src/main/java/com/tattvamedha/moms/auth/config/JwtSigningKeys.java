package com.tattvamedha.moms.auth.config;

import com.nimbusds.jose.JOSEException;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * auth-service's token signing key (RS256). Only auth-service holds the private key; every other service verifies
 * with the public key published at {@code /.well-known/jwks.json}.
 *
 * <p>Where the key comes from, in order:</p>
 * <ol>
 *   <li>{@code moms.security.jwt.private-key}: PKCS#8 PEM text (use a secret store / environment in production);</li>
 *   <li>{@code moms.security.jwt.private-key-file}: a PEM file (default {@code ~/.moms/keys/auth-jwt-signing.pem});</li>
 *   <li>development only: a new 2048-bit key is generated into that file on first start. In production
 *       ({@code MOMS_ENVIRONMENT=prod/production}) a missing key stops the service instead.</li>
 * </ol>
 * Rotation: put the previous public key(s) in {@code moms.security.jwt.previous-public-jwks}; tokens signed with
 * them stay valid until they expire (15 minutes).
 */
public final class JwtSigningKeys {

    private static final Logger log = LoggerFactory.getLogger(JwtSigningKeys.class);

    private final RSAKey signing;
    private final JWKSet published;

    private JwtSigningKeys(RSAKey signing, List<JWK> previous) {
        this.signing = signing;
        List<JWK> keys = new ArrayList<>();
        keys.add(signing.toPublicJWK());
        previous.forEach(k -> keys.add(k.toPublicJWK()));
        this.published = new JWKSet(keys);
    }

    public static JwtSigningKeys load(String pem, String file, String previousJwks, String environment) {
        try {
            String text = pem;
            if (text == null || text.isBlank()) {
                Path path = Path.of(file.replace("~", System.getProperty("user.home")));
                if (Files.exists(path)) {
                    text = Files.readString(path, StandardCharsets.UTF_8);
                } else if (production(environment)) {
                    throw new SecurityConfigurationException("No token signing key: set MOMS_JWT_PRIVATE_KEY (PKCS#8 PEM) "
                            + "or MOMS_JWT_PRIVATE_KEY_FILE. A key is generated automatically only outside production.");
                } else {
                    text = generate(path);
                }
            }
            RSAKey key = fromPem(text);
            List<JWK> previous = previousJwks == null || previousJwks.isBlank() ? List.of() : JWKSet.parse(previousJwks).getKeys();
            log.info("Token signing key ready (RS256) keyId={} previousKeys={}", key.getKeyID(), previous.size());
            return new JwtSigningKeys(key, previous);
        } catch (IOException | java.text.ParseException | java.security.GeneralSecurityException | JOSEException e) {
            throw new SecurityConfigurationException("Token signing key could not be loaded: " + e.getClass().getSimpleName());
        }
    }

    public RSAKey signingKey() {
        return signing;
    }

    public String keyId() {
        return signing.getKeyID();
    }

    /** Public keys only. */
    public JWKSet publicKeys() {
        return published;
    }

    static boolean production(String environment) {
        String e = environment == null ? "" : environment.trim().toLowerCase(Locale.ROOT);
        return e.equals("prod") || e.equals("production");
    }

    static RSAKey fromPem(String pem) throws java.security.GeneralSecurityException, JOSEException {
        String body = pem.replaceAll("-----BEGIN [A-Z ]+-----", "").replaceAll("-----END [A-Z ]+-----", "").replaceAll("\\s", "");
        KeyFactory kf = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey priv = (RSAPrivateCrtKey) kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
        RSAPublicKey pub = (RSAPublicKey) kf.generatePublic(new RSAPublicKeySpec(priv.getModulus(), priv.getPublicExponent()));
        RSAKey withoutId = new RSAKey.Builder(pub).privateKey(priv).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).build();
        return new RSAKey.Builder(withoutId).keyID(withoutId.computeThumbprint().toString()).build();
    }

    private static String generate(Path path) throws IOException, java.security.GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair pair = g.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Files.createDirectories(path.getParent());
        Files.writeString(path, pem, StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows: the file stays in the user's own profile folder.
        }
        log.warn("Generated a new development token signing key at {} (outside production only). Keep this file private.", path);
        return pem;
    }
}
