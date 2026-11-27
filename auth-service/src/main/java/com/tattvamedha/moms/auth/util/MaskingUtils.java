package com.tattvamedha.moms.auth.util;

/** Avoids exposing complete email addresses or mobile numbers in responses and logs. */
public final class MaskingUtils {
    private MaskingUtils() { }

    public static String mask(String value) {
        if (value == null || value.isBlank()) return "***";
        int at = value.indexOf('@');
        if (at > 1) return value.substring(0, 2) + "***" + value.substring(at);
        if (value.length() <= 4) return "****";
        return "***" + value.substring(value.length() - 4);
    }
}
