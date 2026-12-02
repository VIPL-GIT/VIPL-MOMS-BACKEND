package com.tattvamedha.moms.consumer.card;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Phase 25b: the patient card code. "PC1." + 12 random characters + 1 check character (Luhn mod 32), from an alphabet
 * without look-alike characters (no 0/O, 1/I). The check character catches a mistyped or misread code before any
 * lookup. Fits Code 128 (portal) and QR / Code 128 (apps).
 */
public final class PatientCardCode {

    public static final String PREFIX = "PC1.";
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private PatientCardCode() {
    }

    public static String generate() {
        StringBuilder b = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return PREFIX + b + check(b.toString());
    }

    /** Normalises what a scanner or a person typed: trims, upper-cases, and accepts it without the dot. */
    public static String normalise(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().toUpperCase(Locale.ROOT).replace(" ", "").replace("-", "");
        if (s.startsWith("PC1") && !s.startsWith(PREFIX)) {
            s = PREFIX + s.substring(3);
        }
        return s;
    }

    /** True for a well-formed card code whose check character matches. */
    public static boolean valid(String code) {
        if (code == null || !code.startsWith(PREFIX) || code.length() != PREFIX.length() + 13) {
            return false;
        }
        String body = code.substring(PREFIX.length(), code.length() - 1);
        for (char c : body.toCharArray()) {
            if (ALPHABET.indexOf(c) < 0) {
                return false;
            }
        }
        return check(body) == code.charAt(code.length() - 1);
    }

    static char check(String body) {
        int n = ALPHABET.length();
        int factor = 2;
        int sum = 0;
        for (int i = body.length() - 1; i >= 0; i--) {
            int addend = factor * ALPHABET.indexOf(body.charAt(i));
            factor = factor == 2 ? 1 : 2;
            addend = addend / n + addend % n;
            sum += addend;
        }
        return ALPHABET.charAt((n - sum % n) % n);
    }
}
