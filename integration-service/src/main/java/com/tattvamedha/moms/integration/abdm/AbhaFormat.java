package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.util.Locale;
import java.util.regex.Pattern;

/** ABHA number / address format checks and masking (same rules as healthcare-consumer's AbhaIdentifiers). */
public final class AbhaFormat {

    private static final Pattern NUMBER = Pattern.compile("\\d{2}-?\\d{4}-?\\d{4}-?\\d{4}");
    private static final Pattern ADDRESS = Pattern.compile("[a-z0-9][a-z0-9._]{2,49}@[a-z][a-z0-9]{1,19}");

    private AbhaFormat() {
    }

    /** Normalised identifier (14 digits, or lower-case address); rejects anything else. */
    public static String normalise(String text) {
        if (text == null || text.isBlank()) {
            throw new BusinessRuleException("ABHA_REQUIRED", "Enter the ABHA number or ABHA address.");
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (NUMBER.matcher(t.replace(' ', '-')).matches()) {
            return t.replaceAll("[^0-9]", "");
        }
        if (ADDRESS.matcher(t).matches()) {
            return t;
        }
        throw new BusinessRuleException("INVALID_ABHA", "Enter a 14-digit ABHA number (12-3456-7890-1234) or an ABHA address (name@abdm).");
    }

    public static String mask(String normalised) {
        if (normalised == null) {
            return null;
        }
        if (normalised.matches("\\d{14}")) {
            return "XX-XXXX-XXXX-" + normalised.substring(10);
        }
        int at = normalised.indexOf('@');
        if (at <= 0) {
            return null;
        }
        String user = normalised.substring(0, at);
        String shown = user.length() <= 2 ? user.substring(0, 1) : user.substring(0, 2);
        return shown + "*".repeat(Math.max(3, user.length() - shown.length())) + normalised.substring(at);
    }
}
