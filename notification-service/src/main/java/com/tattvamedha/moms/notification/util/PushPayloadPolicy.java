package com.tattvamedha.moms.notification.util;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Push text is shown on lock screens and in notification shades that other people can see. Push templates are
 * therefore rendered with only these non-clinical variables; anything else (patient name, test, medicine,
 * department, diagnosis, amount) renders empty even if a template asks for it.
 */
public final class PushPayloadPolicy {

    public static final Set<String> ALLOWED = Set.of("hospitalName", "appointmentDate", "appointmentTime", "tokenNumber",
            "shiftDate", "notificationId");

    private PushPayloadPolicy() {
    }

    public static Map<String, Object> filter(Map<String, Object> variables) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (variables != null) {
            variables.forEach((k, v) -> {
                if (ALLOWED.contains(k)) safe.put(k, v);
            });
        }
        return safe;
    }
}
