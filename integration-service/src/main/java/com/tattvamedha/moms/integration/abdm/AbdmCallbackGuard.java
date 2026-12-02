package com.tattvamedha.moms.integration.abdm;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks every inbound ABDM message before it is acted on:
 * <ol>
 *   <li>authentication: the caller must present a valid ABDM gateway token ({@link #verifyGatewayToken});</li>
 *   <li>freshness: the TIMESTAMP header must be within {@link #WINDOW} of now (replay protection);</li>
 *   <li>idempotency: a REQUEST-ID already seen on the same path is answered as a duplicate and not processed again.</li>
 * </ol>
 * Gateway-token verification (signature check against ABDM's published keys) needs ABDM credentials and is not
 * built, so {@link #verifyGatewayToken} rejects every token. The freshness and idempotency checks are complete and
 * also guard the mock simulator's messages.
 */
@Component
public class AbdmCallbackGuard {

    static final Duration WINDOW = Duration.ofMinutes(5);

    private final JdbcTemplate jdbc;

    public AbdmCallbackGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public enum Verdict { ACCEPTED, DUPLICATE, STALE, INVALID }

    public record GatewayTokenCheck(boolean valid, String reason) {
    }

    /** Not built: every token is refused until it can be verified against ABDM's keys with issued credentials. */
    public GatewayTokenCheck verifyGatewayToken(String environment, String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return new GatewayTokenCheck(false, "Missing ABDM gateway token.");
        }
        return new GatewayTokenCheck(false, "ABDM gateway-token verification is not configured on this server, so callbacks are not accepted.");
    }

    /** Records the message and says whether to process it. Runs in its own transaction so the record survives. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Verdict admit(String path, String requestId, String timestamp, String environment, UUID tenantId, UUID hospitalId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 80) {
            return Verdict.INVALID;
        }
        Instant at;
        try {
            at = Instant.parse(timestamp);
        } catch (DateTimeParseException | NullPointerException e) {
            return Verdict.INVALID;
        }
        Instant now = Instant.now();
        if (at.isBefore(now.minus(WINDOW)) || at.isAfter(now.plus(Duration.ofMinutes(1)))) {
            record(path, requestId, at, environment, tenantId, hospitalId, "REJECTED", "Timestamp outside the accepted window");
            return Verdict.STALE;
        }
        try {
            jdbc.update("""
                    INSERT INTO abdm_callbacks (id, tenant_id, hospital_id, path, request_id, request_timestamp, environment, status, received_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'ACCEPTED', now())""",
                    UUID.randomUUID(), tenantId, hospitalId, path, requestId, Timestamp.from(at), environment);
            return Verdict.ACCEPTED;
        } catch (DuplicateKeyException e) {
            return Verdict.DUPLICATE;
        }
    }

    private void record(String path, String requestId, Instant at, String environment, UUID tenantId, UUID hospitalId, String status, String detail) {
        jdbc.update("""
                INSERT INTO abdm_callbacks (id, tenant_id, hospital_id, path, request_id, request_timestamp, environment, status, detail, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now()) ON CONFLICT (path, request_id) DO NOTHING""",
                UUID.randomUUID(), tenantId, hospitalId, path, requestId, Timestamp.from(at), environment, status, detail);
    }
}
