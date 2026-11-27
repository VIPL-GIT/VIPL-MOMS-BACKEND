package com.tattvamedha.moms.auth.util;

import java.util.Locale;

/** Normalizes login identifiers before storage and lookup. */
public final class IdentityNormalizer {
    private IdentityNormalizer() { }

    public static String username(String value) {
        return normalizeText(value);
    }

    public static String email(String value) {
        return value == null || value.isBlank()
                ? null
                : value.trim().toLowerCase(Locale.ROOT);
    }

    public static String mobile(String value) {
        return value == null || value.isBlank()
                ? null
                : value.replaceAll("[^0-9+]", "");
    }

    public static String normalizeText(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeMobile(String value) {
        return mobile(value);
    }
}
