package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.DeviceRegistrationRequest;
import com.tattvamedha.moms.notification.dto.DeviceResponse;
import com.tattvamedha.moms.notification.entity.DeviceToken;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.repository.DeviceTokenRepository;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FCM device tokens: register/refresh on sign-in and on token refresh, revoke on sign-out, on "log out all devices",
 * and when FCM reports the token dead. Tokens are looked up by SHA-256 hash and never logged or returned.
 */
@Service
public class DeviceTokenService {

    private static final Logger log = LoggerFactory.getLogger(DeviceTokenService.class);

    private final DeviceTokenRepository tokens;
    private final CurrentActorService actors;

    public DeviceTokenService(DeviceTokenRepository tokens, CurrentActorService actors) {
        this.tokens = tokens;
        this.actors = actors;
    }

    @Transactional
    public DeviceResponse register(DeviceRegistrationRequest r) {
        UUID userId = actors.requiredUserId();
        UUID tenantId = actors.tenantClaim().orElse(null);
        UUID hospitalId = actors.claimUuid("hospitalId").orElse(null);
        if (!"PATIENT".equals(r.app()) && (tenantId == null || hospitalId == null)) {
            // Staff and web devices are bound to the hospital they signed in to: no hospital, no push.
            throw new NotificationValidationException("HOSPITAL_SCOPE_REQUIRED",
                    "Sign in to a hospital before enabling notifications on this device.");
        }
        String hash = hash(r.token());
        Instant now = Instant.now();
        DeviceToken t = tokens.findByTokenHash(hash).orElseGet(DeviceToken::new);
        if (t.getUserId() != null && !t.getUserId().equals(userId)) {
            // Same physical device, different person signed in: the previous user must stop receiving pushes here.
            log.info("Device token moved to another user deviceTokenId={} app={}", t.getId(), r.app());
        }
        t.setUserId(userId);
        t.setSessionId(actors.claimUuid("sessionId").or(() -> actors.claimUuid("sid")).orElse(null));
        t.setTenantId(tenantId);
        t.setHospitalId("PATIENT".equals(r.app()) ? null : hospitalId);
        t.setApp(r.app());
        t.setPlatform(r.platform());
        t.setToken(r.token().trim());
        t.setTokenHash(hash);
        t.setDeviceId(r.deviceId());
        t.setDeviceName(r.deviceName());
        t.setAppVersion(r.appVersion());
        t.setLocale(r.locale());
        t.setStatus("ACTIVE");
        t.setLastSeenAt(now);
        t.setRevokedAt(null);
        t.setRevokedReason(null);
        t = tokens.save(t);
        log.info("Device registered deviceTokenId={} userId={} app={} platform={}", t.getId(), userId, r.app(), r.platform());
        return view(t);
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> mine() {
        return tokens.findByUserIdAndStatusOrderByLastSeenAtDesc(actors.requiredUserId(), "ACTIVE").stream().map(this::view).toList();
    }

    @Transactional
    public DeviceResponse revoke(UUID id) {
        DeviceToken t = tokens.findById(id).filter(x -> x.getUserId().equals(actors.requiredUserId()))
                .orElseThrow(() -> new ResourceNotFoundException("Device not found"));
        return view(revoke(t, "USER_REMOVED"));
    }

    @Transactional
    public void unregister(String token) {
        UUID userId = actors.requiredUserId();
        // Unknown or someone else's token: nothing to do, and nothing revealed.
        tokens.findByTokenHash(hash(token)).filter(t -> t.getUserId().equals(userId)).ifPresent(t -> revoke(t, "SIGNED_OUT"));
    }

    /** "Log out all devices", account disabled or deleted (called by auth-service with a service token). */
    @Transactional
    public int revokeAllForUser(UUID userId, String reason) {
        return revokeForUser(userId, null, null, reason);
    }

    /**
     * auth-service after revoking sessions: {@code session} only that session's devices; {@code exceptSession}
     * every device except those of the session that stays signed in; neither: all devices.
     */
    @Transactional
    public int revokeForUser(UUID userId, UUID session, UUID exceptSession, String reason) {
        String why = reason == null || reason.isBlank() ? "ALL_SESSIONS_REVOKED" : (reason.length() > 60 ? reason.substring(0, 60) : reason);
        Instant now = Instant.now();
        int n = session != null ? tokens.revokeForSession(userId, session, why, now)
                : exceptSession != null ? tokens.revokeAllForUserExcept(userId, exceptSession, why, now)
                : tokens.revokeAllForUser(userId, why, now);
        log.info("Device tokens revoked userId={} count={} session={} exceptSession={} reason={}", userId, n, session, exceptSession, why);
        return n;
    }

    /** FCM reported the token as no longer valid. */
    @Transactional
    public void markInvalid(UUID deviceTokenId, String code) {
        tokens.findById(deviceTokenId).ifPresent(t -> revoke(t, "FCM_" + (code == null ? "UNREGISTERED" : code)));
    }

    private DeviceToken revoke(DeviceToken t, String reason) {
        if ("ACTIVE".equals(t.getStatus())) {
            t.setStatus("REVOKED");
            t.setRevokedAt(Instant.now());
            t.setRevokedReason(reason.length() > 60 ? reason.substring(0, 60) : reason);
            log.info("Device token revoked deviceTokenId={} reason={}", t.getId(), t.getRevokedReason());
        }
        return tokens.save(t);
    }

    private DeviceResponse view(DeviceToken t) {
        return new DeviceResponse(t.getId(), t.getApp(), t.getPlatform(), t.getDeviceName(), t.getAppVersion(), t.getStatus(),
                t.getLastSeenAt(), t.getCreatedAt());
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
