package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class RecipientNormalizer {
    private static final Pattern EMAIL = Pattern.compile("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,63}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    public String normalize(NotificationChannel channel, String destination) {
        if (destination == null || destination.isBlank()) throw new NotificationValidationException("DESTINATION_REQUIRED", "Recipient destination is required");
        return switch (channel) {
            case EMAIL -> normalizeEmail(destination);
            case SMS, WHATSAPP -> normalizeMobile(destination);
            case IN_APP, PUSH -> destination.trim();
        };
    }
    private String normalizeEmail(String value) { String normalized=value.trim().toLowerCase(Locale.ROOT); if(!EMAIL.matcher(normalized).matches()) throw new NotificationValidationException("INVALID_EMAIL_DESTINATION","Invalid email destination"); return normalized; }
    private String normalizeMobile(String value) { String normalized=value.trim().replaceAll("[\\s()\\-]",""); if(normalized.matches("[6-9]\\d{9}"))normalized="+91"+normalized; else if(normalized.matches("91[6-9]\\d{9}"))normalized="+"+normalized; else if(normalized.startsWith("00"))normalized="+"+normalized.substring(2); if(!E164.matcher(normalized).matches())throw new NotificationValidationException("INVALID_MOBILE_DESTINATION","Mobile or WhatsApp destination must be a valid E.164 number"); return normalized; }
    public String mask(NotificationChannel channel,String destination){if(destination==null||destination.isBlank())return "***";if(channel==NotificationChannel.IN_APP)return "IN_APP";if(channel==NotificationChannel.EMAIL){int at=destination.indexOf('@');if(at<=1)return "***"+destination.substring(Math.max(0,at));return destination.charAt(0)+"***"+destination.substring(at);}String digits=destination.replaceAll("\\D","");return digits.length()<=4?"****":"***"+digits.substring(digits.length()-4);}
}
