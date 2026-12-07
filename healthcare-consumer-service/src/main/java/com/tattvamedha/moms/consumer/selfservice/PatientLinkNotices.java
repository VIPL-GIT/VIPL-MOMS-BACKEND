package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * What patient-app linking needs from other services: organisation names (tenant-service), an app account's verified
 * contacts and the app account that uses a contact (auth-service), and the messages it sends (notification-service).
 * Codes are sent synchronously and never stored in plain text; the "record linked" notice is sent after the link is
 * committed and a failure to send it never undoes the link (it is logged for the administrator).
 */
@Component
public class PatientLinkNotices {

    private static final Logger log = LoggerFactory.getLogger(PatientLinkNotices.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final InternalServiceClient services;
    private final Map<UUID, CachedName> names = new ConcurrentHashMap<>();

    public PatientLinkNotices(InternalServiceClient services) {
        this.services = services;
    }

    private record CachedName(String name, long until) {
    }

    /** A contact a code or notice goes to: channel SMS or EMAIL. */
    public record Destination(String channel, String address) {
        public String masked() {
            return "EMAIL".equals(channel) ? maskEmail(address) : maskMobile(address);
        }
    }

    public record AppContacts(String mobile, String email, String displayName) {
        boolean isEmpty() {
            return mobile == null && email == null;
        }
    }

    public record AppAccount(UUID userId, String displayName, String matchedBy) {
    }

    /** Organisation (tenant) names, cached for 10 minutes. A lookup failure shows a neutral label, never an error. */
    public Map<UUID, String> organisationNames(java.util.Collection<UUID> tenantIds) {
        Map<UUID, String> out = new LinkedHashMap<>();
        List<UUID> missing = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (UUID id : tenantIds) {
            CachedName c = names.get(id);
            if (c != null && c.until() > now) out.put(id, c.name()); else if (!missing.contains(id)) missing.add(id);
        }
        if (!missing.isEmpty()) {
            try {
                String ids = String.join(",", missing.stream().map(UUID::toString).toList());
                Map<String, Object> body = services.getOptional("tenant-service", "/api/v1/internal/tenants/names?ids=" + ids, null, null,
                        new ParameterizedTypeReference<Map<String, Object>>() { }).orElse(Map.of());
                Object found = body.get("names");
                if (names.size() > 5_000) names.clear();
                for (UUID id : missing) {
                    Object n = found instanceof Map<?, ?> m ? m.get(id.toString()) : null;
                    String name = n == null ? "Hospital organisation" : n.toString();
                    names.put(id, new CachedName(name, now + 600_000));
                    out.put(id, name);
                }
            } catch (RuntimeException e) {
                log.warn("Organisation name lookup failed count={} error={}", missing.size(), e.getClass().getSimpleName());
                missing.forEach(id -> out.put(id, "Hospital organisation"));
            }
        }
        return out;
    }

    public String organisationName(UUID tenantId) {
        return organisationNames(List.of(tenantId)).getOrDefault(tenantId, "Hospital organisation");
    }

    /** The mobile (10 digits) and email this app account has verified by OTP. Empty if none, or not a patient account. */
    public AppContacts verifiedContacts(UUID userId) {
        Map<String, Object> body = services.getOptional("auth-service", "/internal/patient-accounts/" + userId + "/verified-contacts",
                null, null, new ParameterizedTypeReference<Map<String, Object>>() { }).orElse(Map.of());
        return new AppContacts(text(body.get("mobile")), text(body.get("email")), text(body.get("displayName")));
    }

    /** The Swastya app accounts that use (and have verified) this mobile or email. At most two are returned. */
    public List<AppAccount> appAccountsUsing(String mobile, String email) {
        String query = mobile != null ? "mobile=" + mobile : "email=" + java.net.URLEncoder.encode(email, java.nio.charset.StandardCharsets.UTF_8);
        Map<String, Object> body = services.getOptional("auth-service", "/internal/patient-accounts?" + query, null, null,
                new ParameterizedTypeReference<Map<String, Object>>() { }).orElse(Map.of());
        List<AppAccount> out = new ArrayList<>();
        if (body.get("accounts") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && m.get("userId") != null) {
                    out.add(new AppAccount(UUID.fromString(m.get("userId").toString()), text(m.get("displayName")), text(m.get("matchedBy"))));
                }
            }
        }
        return out;
    }

    public void sendCode(UUID tenantId, UUID challengeId, List<Destination> to, String otp, String organisation) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("otp", otp);
        vars.put("expiresInMinutes", 10);
        vars.put("organisation", organisation);
        send(tenantId, "patient-link-" + challengeId, "PATIENT_LINK_OTP", vars, to);
    }

    /**
     * After the link commits: tell the record's own mobile/email that the record was linked to an app account, so a
     * patient whose old number now belongs to someone else finds out. Best effort; never undoes the link.
     */
    public void linkedNoticeAfterCommit(UUID tenantId, UUID linkId, List<Destination> to, String organisation, String uhid, String linkedBy) {
        if (to.isEmpty()) {
            log.info("Record-linked notice not sent: no mobile or email on the record linkId={}", linkId);
            return;
        }
        Runnable task = () -> {
            try {
                Map<String, Object> vars = new LinkedHashMap<>();
                vars.put("organisation", organisation);
                vars.put("uhidLast4", uhid == null || uhid.length() < 4 ? uhid : uhid.substring(uhid.length() - 4));
                vars.put("linkedOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).format(DAY));
                vars.put("linkedBy", linkedBy);
                send(tenantId, "patient-linked-" + linkId, "PATIENT_APP_LINKED", vars, to);
            } catch (RuntimeException e) {
                log.warn("Record-linked notice could not be sent linkId={} error={}", linkId, e.getClass().getSimpleName());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** Front desk invitation to the Swastya app (SMS and/or email to the record's contacts). */
    public void invitation(UUID tenantId, UUID patientId, List<Destination> to, String hospital, String uhid, String appUrl) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("hospital", hospital);
        vars.put("uhid", uhid);
        vars.put("appUrl", appUrl);
        send(tenantId, "patient-app-invite-" + patientId + "-" + System.currentTimeMillis() / 60_000, "PATIENT_APP_INVITATION", vars, to);
    }

    private void send(UUID tenantId, String key, String type, Map<String, Object> vars, List<Destination> to) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("idempotencyKey", key);
        request.put("tenantId", tenantId);
        request.put("type", type);
        request.put("priority", "HIGH");
        request.put("bypassPreferences", false);
        request.put("commonVariables", vars);
        request.put("recipients", to.stream().map(d -> Map.of("channel", d.channel(), "destination", d.address())).toList());
        services.post("notification-service", "/api/notifications/v1/notifications", tenantId, null, key, request,
                new ParameterizedTypeReference<Map<String, Object>>() { });
    }

    /** The record's contacts as destinations: mobile by SMS, email by EMAIL. */
    public static List<Destination> destinations(String mobile, String email) {
        List<Destination> out = new ArrayList<>();
        if (mobile != null && !mobile.isBlank()) out.add(new Destination("SMS", mobile.trim()));
        if (email != null && !email.isBlank()) out.add(new Destination("EMAIL", email.trim()));
        return out;
    }

    static String maskMobile(String mobile) {
        String m = mobile.trim();
        return m.length() <= 4 ? "****" : "*".repeat(m.length() - 4) + m.substring(m.length() - 4);
    }

    static String maskEmail(String email) {
        String e = email.trim();
        int at = e.indexOf('@');
        if (at <= 0) return "****";
        return e.charAt(0) + "***" + e.substring(at);
    }

    /** "R*** K." from first and last name. */
    static String maskName(String first, String last) {
        String f = first == null || first.isBlank() ? "*" : first.trim().substring(0, 1).toUpperCase(Locale.ROOT) + "***";
        String l = last == null || last.isBlank() ? "" : " " + last.trim().substring(0, 1).toUpperCase(Locale.ROOT) + ".";
        return f + l;
    }

    private static String text(Object o) {
        return o == null || o.toString().isBlank() ? null : o.toString();
    }

    static Optional<String> lower(String s) {
        return s == null || s.isBlank() ? Optional.empty() : Optional.of(s.trim().toLowerCase(Locale.ROOT));
    }
}
