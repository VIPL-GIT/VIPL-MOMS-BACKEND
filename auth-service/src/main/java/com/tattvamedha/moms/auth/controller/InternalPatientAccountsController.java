package com.tattvamedha.moms.auth.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Swastya patient app accounts, for healthcare-consumer-service only (service tokens; the gateway refuses every
 * /internal/** path from outside: it has no route there).
 *
 * <ul>
 *   <li>{@code verified-contacts}: the mobile number and email an app account has proved by OTP. The app uses these to
 *       find hospital records with the same contacts; an unverified contact is never returned.</li>
 *   <li>{@code patient-accounts?mobile=|email=}: the front desk links a patient's record to the app account that uses
 *       the record's mobile or email. Only active patient accounts with that contact verified are returned.</li>
 * </ul>
 * Staff and administrator accounts are never returned, even when they share the contact (V48).
 */
@RestController
public class InternalPatientAccountsController {

    private final JdbcTemplate jdbc;

    public InternalPatientAccountsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/internal/patient-accounts/{userId}/verified-contacts")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> verifiedContacts(@PathVariable UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT normalized_mobile, mobile_verified, normalized_email, email_verified, display_name FROM auth_user_accounts
                WHERE id = ? AND user_type = 'HEALTHCARE_USER_CONSUMER' AND account_status = 'ACTIVE'""", userId);
        if (rows.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Map<String, Object> r = rows.get(0);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", userId);
        body.put("displayName", r.get("display_name"));
        body.put("mobile", Boolean.TRUE.equals(r.get("mobile_verified")) ? nationalMobile((String) r.get("normalized_mobile")) : null);
        body.put("email", Boolean.TRUE.equals(r.get("email_verified")) ? r.get("normalized_email") : null);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/internal/patient-accounts")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public Map<String, Object> byContact(@RequestParam(required = false) String mobile, @RequestParam(required = false) String email) {
        List<Map<String, Object>> found;
        String national = nationalMobile(mobile);
        if (national != null) {
            found = jdbc.query("""
                    SELECT id, display_name, 'MOBILE' FROM auth_user_accounts
                    WHERE user_type = 'HEALTHCARE_USER_CONSUMER' AND account_status = 'ACTIVE' AND mobile_verified
                      AND normalized_mobile IN (?, ?, ?, ?) LIMIT 2""",
                    (rs, i) -> row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)),
                    national, "+91" + national, "91" + national, "0" + national);
        } else if (email != null && email.contains("@")) {
            found = jdbc.query("""
                    SELECT id, display_name, 'EMAIL' FROM auth_user_accounts
                    WHERE user_type = 'HEALTHCARE_USER_CONSUMER' AND account_status = 'ACTIVE' AND email_verified
                      AND normalized_email = ? LIMIT 2""",
                    (rs, i) -> row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)),
                    email.trim().toLowerCase(Locale.ROOT));
        } else {
            found = List.of();
        }
        return Map.of("accounts", found);
    }

    private static Map<String, Object> row(UUID id, String displayName, String matchedBy) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", id);
        m.put("displayName", displayName);
        m.put("matchedBy", matchedBy);
        return m;
    }

    /** The 10-digit Indian number inside +91XXXXXXXXXX, 91XXXXXXXXXX, 0XXXXXXXXXX or XXXXXXXXXX; null otherwise. */
    static String nationalMobile(String value) {
        if (value == null) return null;
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) digits = digits.substring(2);
        if (digits.length() == 11 && digits.startsWith("0")) digits = digits.substring(1);
        return digits.matches("[6-9][0-9]{9}") ? digits : null;
    }
}
