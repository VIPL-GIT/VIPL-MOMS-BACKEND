package com.tattvamedha.moms.consumer.abha;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Protection of national health identifiers (ABHA number, ABHA address) at rest.
 *
 * <ul>
 *   <li>{@link #encrypt}/{@link #decrypt}: AES-256-GCM with a random 96-bit IV per value.</li>
 *   <li>{@link #hash}: HMAC-SHA256 with a separate derived key, for exact lookup. A plain hash would not do: ABHA
 *       numbers are 14 digits, so an unkeyed hash could be reversed by enumeration.</li>
 * </ul>
 * The key material comes from {@code MOMS_IDENTITY_ENCRYPTION_KEY} (at least 32 characters). Changing it makes
 * existing values unreadable and unsearchable, so rotation means re-encrypting the table with both keys loaded.
 * Nothing here ever logs a value.
 */
@Component
public class IdentifierProtector {

    private static final Logger log = LoggerFactory.getLogger(IdentifierProtector.class);
    static final String DEV_DEFAULT = "local-dev-only-identity-encryption-key-change-me";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec encryptionKey;
    private final SecretKeySpec hashKey;

    public IdentifierProtector(@Value("${moms.identity.encryption-key}") String keyMaterial) throws Exception {
        if (keyMaterial == null || keyMaterial.length() < 32) {
            throw new IllegalStateException("moms.identity.encryption-key must be at least 32 characters");
        }
        if (DEV_DEFAULT.equals(keyMaterial)) {
            log.warn("ABHA identifiers are protected with the local development key. Set MOMS_IDENTITY_ENCRYPTION_KEY "
                    + "in every shared or production environment.");
        }
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        this.encryptionKey = new SecretKeySpec(sha.digest(("enc:" + keyMaterial).getBytes(StandardCharsets.UTF_8)), "AES");
        sha.reset();
        this.hashKey = new SecretKeySpec(sha.digest(("mac:" + keyMaterial).getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
    }

    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException("Identifier encryption failed");
        }
    }

    public String decrypt(String encoded) {
        if (encoded == null) {
            return null;
        }
        try {
            byte[] all = Base64.getDecoder().decode(encoded);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Identifier decryption failed (wrong MOMS_IDENTITY_ENCRYPTION_KEY?)");
        }
    }

    /** Keyed hash of an already normalised identifier; null in, null out. */
    public String hash(String normalised) {
        if (normalised == null) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hashKey);
            return HexFormat.of().formatHex(mac.doFinal(normalised.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Identifier hashing failed");
        }
    }
}
