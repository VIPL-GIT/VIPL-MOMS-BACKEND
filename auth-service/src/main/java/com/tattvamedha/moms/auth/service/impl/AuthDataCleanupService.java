package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Scheduled retention cleanup for expired authentication records and old audit attempts. */
@Service
public class AuthDataCleanupService {
    private static final Logger log = LoggerFactory.getLogger(AuthDataCleanupService.class);
    private final NamedParameterJdbcTemplate jdbc;
    private final AuthSecurityProperties properties;

    public AuthDataCleanupService(
            NamedParameterJdbcTemplate jdbc,
            AuthSecurityProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${moms.security.cleanup-fixed-delay-millis:21600000}")
    @Transactional
    public void cleanup() {
        if (!properties.isCleanupEnabled()) return;
        Instant now = Instant.now();
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("otpChallenges", delete(
                "DELETE FROM auth_otp_challenges WHERE expires_at < :cutoff",
                now.minus(properties.getExpiredTokenRetentionDays(), ChronoUnit.DAYS)));
        counts.put("actionTokens", delete(
                "DELETE FROM auth_account_action_tokens WHERE expires_at < :cutoff",
                now.minus(properties.getExpiredTokenRetentionDays(), ChronoUnit.DAYS)));
        counts.put("refreshTokens", delete(
                "DELETE FROM auth_refresh_tokens WHERE expires_at < :cutoff",
                now.minus(properties.getExpiredTokenRetentionDays(), ChronoUnit.DAYS)));
        counts.put("sessions", delete(
                "DELETE FROM auth_user_sessions s WHERE s.expires_at < :cutoff "
                        + "AND s.status <> 'ACTIVE' AND NOT EXISTS "
                        + "(SELECT 1 FROM auth_refresh_tokens r WHERE r.session_id = s.id)",
                now.minus(properties.getExpiredTokenRetentionDays(), ChronoUnit.DAYS)));
        counts.put("loginAttempts", delete(
                "DELETE FROM auth_login_attempts WHERE attempted_at < :cutoff",
                now.minus(properties.getLoginAttemptRetentionDays(), ChronoUnit.DAYS)));
        counts.put("securityEvents", delete(
                "DELETE FROM auth_security_events WHERE occurred_at < :cutoff",
                now.minus(properties.getSecurityEventRetentionDays(), ChronoUnit.DAYS)));
        log.info("Authentication retention cleanup completed counts={}", counts);
    }

    private int delete(String sql, Instant cutoff) {
        return jdbc.update(sql, Map.of("cutoff", Timestamp.from(cutoff)));
    }
}
