package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** HMAC hashes OTPs, refresh tokens, nonces and device identifiers. */
@Service
public class SecureHashService {
    private static final Logger log = LoggerFactory.getLogger(SecureHashService.class);
    private final byte[] pepper;

    public SecureHashService(AuthSecurityProperties properties) {
        if (properties.getHashPepper() == null
                || properties.getHashPepper().length() < 32) {
            throw new SecurityConfigurationException(
                    "MOMS_HASH_PEPPER must contain at least 32 characters");
        }
        this.pepper = properties.getHashPepper()
                .getBytes(StandardCharsets.UTF_8);
        log.info("Secure hashing service initialized");
    }

    public String hash(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new SecurityConfigurationException(
                    "Unable to calculate secure hash");
        }
    }

    public boolean matches(String value, String expectedHash) {
        return MessageDigest.isEqual(
                hash(value).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }
}
