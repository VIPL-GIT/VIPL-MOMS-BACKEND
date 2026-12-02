package com.tattvamedha.moms.consumer.abha;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normalising, recognising and masking ABHA identifiers.
 *
 * <ul>
 *   <li>ABHA number: 14 digits, commonly written 12-3456-7890-1234. Stored and hashed as the 14 digits.</li>
 *   <li>ABHA address: {@code name@domain}, where the domain names the consent manager (for example {@code @sbx} in
 *       the ABDM sandbox, {@code @abdm} in production). Stored and hashed lower-case.</li>
 * </ul>
 * Format checks only; whether an identifier exists is answered by ABDM verification, never here.
 */
public final class AbhaIdentifiers {

    private static final Pattern NUMBER = Pattern.compile("\\d{2}-?\\d{4}-?\\d{4}-?\\d{4}");
    private static final Pattern ADDRESS = Pattern.compile("[a-z0-9][a-z0-9._]{2,49}@[a-z][a-z0-9]{1,19}");

    private AbhaIdentifiers() {
    }

    /** True when the text is written like an ABHA number (14 digits, optional dashes or spaces). */
    public static boolean looksLikeNumber(String text) {
        return text != null && NUMBER.matcher(text.trim().replace(' ', '-')).matches();
    }

    /** True when the text is written like an ABHA address. */
    public static boolean looksLikeAddress(String text) {
        return text != null && ADDRESS.matcher(text.trim().toLowerCase(Locale.ROOT)).matches();
    }

    /** The 14 digits, or null for blank input; rejects anything else. */
    public static String normaliseNumber(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (!looksLikeNumber(text)) {
            throw new BusinessRuleException("INVALID_ABHA_NUMBER", "ABHA number must be 14 digits (for example 12-3456-7890-1234).");
        }
        return text.replaceAll("[^0-9]", "");
    }

    /** Lower-case address, or null for blank input; rejects anything else. */
    public static String normaliseAddress(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String a = text.trim().toLowerCase(Locale.ROOT);
        if (!ADDRESS.matcher(a).matches()) {
            throw new BusinessRuleException("INVALID_ABHA_ADDRESS", "ABHA address must look like name@abdm.");
        }
        return a;
    }

    /** {@code XX-XXXX-XXXX-1234}: only the last four digits are shown. */
    public static String maskNumber(String digits) {
        if (digits == null || digits.length() != 14) {
            return null;
        }
        return "XX-XXXX-XXXX-" + digits.substring(10);
    }

    /** {@code ra*****@abdm}: the first two characters and the domain. */
    public static String maskAddress(String address) {
        if (address == null) {
            return null;
        }
        int at = address.indexOf('@');
        if (at < 0) {
            return null;
        }
        String user = address.substring(0, at);
        String shown = user.length() <= 2 ? user.substring(0, 1) : user.substring(0, 2);
        return shown + "*".repeat(Math.max(3, user.length() - shown.length())) + address.substring(at);
    }
}
