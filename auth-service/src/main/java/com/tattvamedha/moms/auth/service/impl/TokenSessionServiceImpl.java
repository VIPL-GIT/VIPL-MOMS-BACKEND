package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.response.SessionListResponse;
import com.tattvamedha.moms.auth.dto.response.SessionResponse;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.entity.RefreshToken;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserSession;
import com.tattvamedha.moms.auth.entity.enums.*;
import com.tattvamedha.moms.auth.exception.InvalidTokenException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.repository.RefreshTokenRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserSessionRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenSessionServiceImpl implements TokenSessionService {
    private static final Logger log = LoggerFactory.getLogger(TokenSessionServiceImpl.class);
    private final UserSessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final UserAccountRepository users;
    private final SecureHashService hashService;
    private final AuthorityService authorityService;
    private final JwtTokenService jwtTokenService;
    private final SecurityEventService eventService;
    private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.auth.integration.notification.NotificationDeviceGateway pushDevices;
    /** Which application the account may use; absent only in narrow unit tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.auth.security.SignInChannelPolicy channelPolicy;
    /** Publishes sign-outs for the gateway; absent only in narrow unit tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.auth.session.SessionRevocationFeed revocationFeed;

    public TokenSessionServiceImpl(UserSessionRepository sessions, RefreshTokenRepository refreshTokens,
            UserAccountRepository users, SecureHashService hashService, AuthorityService authorityService,
            JwtTokenService jwtTokenService,
            SecurityEventService eventService, AuthSecurityProperties properties) {
        this.sessions = sessions; this.refreshTokens = refreshTokens; this.users = users;
        this.hashService = hashService; this.authorityService = authorityService;
        this.jwtTokenService = jwtTokenService;
        this.eventService = eventService; this.properties = properties;
    }

    @Override
    @Transactional
    public TokenResponse create(
            UserAccount user,
            LoginMethod method,
            ClientRequestMetadata metadata) {
        if (channelPolicy != null) channelPolicy.check(user);
        replaceSameDeviceSession(user, metadata);
        enforceSessionLimit(user, metadata);

        UserSession session = new UserSession();
        session.setUserAccountId(user.getId());
        session.setLoginMethod(method);
        session.setDeviceHash(metadata.deviceHash());
        session.setIpAddress(metadata.ipAddress());
        session.setUserAgent(metadata.userAgent());
        session.setExpiresAt(
                Instant.now().plus(properties.getRefreshTokenDays(), ChronoUnit.DAYS));

        // Flush before token creation so the JWT can only reference a persisted,
        // ACTIVE session. This avoids issuing a token for an older revoked session.
        session = sessions.saveAndFlush(session);

        Set<String> authorities = authorityService.resolve(user.getId());
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.issue(
                user,
                session.getId(),
                method,
                authorities);
        RawRefreshToken refreshToken = createRefreshToken(
                user.getId(),
                session.getId(),
                UUID.randomUUID());

        eventService.record(
                user.getId(),
                SecurityEventType.SESSION_CREATED,
                SecurityEventSeverity.INFO,
                "Authenticated session created using " + method
                        + " sessionId=" + session.getId(),
                metadata);
        log.info(
                "Session created userId={} sessionId={} method={} deviceHashPresent={}",
                user.getId(),
                session.getId(),
                method,
                metadata.deviceHash() != null);

        return new TokenResponse(
                accessToken.value(),
                refreshToken.raw(),
                "Bearer",
                accessToken.expiresAt(),
                refreshToken.expiresAt(),
                user.getId(),
                user.getUsername(),
                user.getUserType(),
                authorities,
                session.getId(),
                metadata.deviceIdentifier());
    }

    @Override @Transactional
    public TokenResponse refresh(String rawRefreshToken, ClientRequestMetadata metadata) {
        RefreshToken current = refreshTokens.findByTokenHash(hashService.hash(rawRefreshToken))
                .orElseThrow(() -> new InvalidTokenException("Refresh token is invalid"));
        if (current.getStatus() != RefreshTokenStatus.ACTIVE || current.isExpired(Instant.now())) {
            if (current.getStatus() == RefreshTokenStatus.ROTATED) {
                revokeFamily(current.getTokenFamilyId(), "Refresh token reuse detected");
                eventService.record(current.getUserAccountId(), SecurityEventType.TOKEN_REUSE_DETECTED,
                        SecurityEventSeverity.CRITICAL, "Refresh token reuse detected", metadata);
            }
            throw new InvalidTokenException("Refresh token is expired or revoked");
        }
        UserAccount user = users.findById(current.getUserAccountId())
                .orElseThrow(() -> new InvalidTokenException("Token user no longer exists"));
        if (!user.isActive() || user.isFirstLoginSetupRequired()) throw new InvalidTokenException("Token user account is not active");
        if (channelPolicy != null) channelPolicy.check(user); // access switched off since sign-in
        UserSession session = sessions.findById(current.getSessionId())
                .orElseThrow(() -> new InvalidTokenException("Session does not exist"));
        if (!session.isActiveAt(Instant.now())) throw new InvalidTokenException("Session has expired or was revoked");
        current.setStatus(RefreshTokenStatus.ROTATED); current.setLastUsedAt(Instant.now());
        RawRefreshToken next = createRefreshToken(user.getId(), session.getId(), current.getTokenFamilyId());
        current.setRotatedToId(next.entityId()); session.touch(Instant.now());
        Set<String> authorities = authorityService.resolve(user.getId());
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.issue(user, session.getId(), session.getLoginMethod(), authorities, session.getAuthenticatedAt());
        eventService.record(user.getId(), SecurityEventType.TOKEN_ROTATED, SecurityEventSeverity.INFO, "Refresh token rotated", metadata);
        return new TokenResponse(
                accessToken.value(),
                next.raw(),
                "Bearer",
                accessToken.expiresAt(),
                next.expiresAt(),
                user.getId(),
                user.getUsername(),
                user.getUserType(),
                authorities,
                session.getId(),
                metadata.deviceIdentifier());
    }

    @Override @Transactional
    public TokenResponse reauthenticated(UserAccount user, UUID sessionId, ClientRequestMetadata metadata) {
        UserSession session = sessions.findByIdAndUserAccountId(sessionId, user.getId())
                .orElseThrow(() -> new InvalidTokenException("Session does not exist"));
        Instant now = Instant.now();
        if (!session.isActiveAt(now)) throw new InvalidTokenException("Session has expired or was revoked");
        session.setAuthenticatedAt(now);
        session.touch(now);
        Set<String> authorities = authorityService.resolve(user.getId());
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.issue(user, session.getId(), session.getLoginMethod(), authorities, now);
        eventService.record(user.getId(), SecurityEventType.PASSWORD_LOGIN_SUCCEEDED, SecurityEventSeverity.INFO,
                "Identity confirmed again for a sensitive action", metadata);
        return new TokenResponse(accessToken.value(), null, "Bearer", accessToken.expiresAt(), null,
                user.getId(), user.getUsername(), user.getUserType(), authorities, session.getId(), metadata.deviceIdentifier());
    }

    @Override @Transactional
    public void logout(String rawRefreshToken, ClientRequestMetadata metadata) {
        RefreshToken token = refreshTokens.findByTokenHash(hashService.hash(rawRefreshToken))
                .orElseThrow(() -> new InvalidTokenException("Refresh token is invalid"));
        UserSession session = sessions.findById(token.getSessionId())
                .orElseThrow(() -> new InvalidTokenException("Session does not exist"));
        revokeSessionInternal(session, SessionStatus.LOGGED_OUT, "User logout");
        eventService.record(token.getUserAccountId(), SecurityEventType.SESSION_REVOKED,
                SecurityEventSeverity.INFO, "User logged out", metadata);
        if (pushDevices != null) pushDevices.revokeAfterCommit(token.getUserAccountId(), session.getId(), null, "SIGNED_OUT");
    }

    @Override @Transactional
    public void revokeAllForUser(UUID userId, String reason, ClientRequestMetadata metadata) {
        int count = 0;
        for (UserSession session : sessions.findAllByUserAccountIdAndStatus(userId, SessionStatus.ACTIVE)) {
            revokeSessionInternal(session, SessionStatus.REVOKED, reason); count++;
        }
        eventService.record(userId, SecurityEventType.SESSION_REVOKED, SecurityEventSeverity.WARNING,
                reason + " (sessions=" + count + ")", metadata);
        if (pushDevices != null) pushDevices.revokeAfterCommit(userId, null, null, "ALL_SESSIONS_REVOKED");
    }

    @Override @Transactional
    public int revokeAllForUserExcept(UUID userId, UUID retainedSessionId, String reason, ClientRequestMetadata metadata) {
        int count = 0;
        for (UserSession session : sessions.findAllByUserAccountIdAndStatus(userId, SessionStatus.ACTIVE)) {
            if (!session.getId().equals(retainedSessionId)) { revokeSessionInternal(session, SessionStatus.REVOKED, reason); count++; }
        }
        eventService.record(userId, SecurityEventType.SESSION_LOGOUT_OTHERS, SecurityEventSeverity.WARNING,
                reason + " (sessions=" + count + ")", metadata);
        if (pushDevices != null) pushDevices.revokeAfterCommit(userId, null, retainedSessionId, "OTHER_SESSIONS_REVOKED");
        return count;
    }

    @Override @Transactional
    public int revokeSession(UUID userId, UUID sessionId, String reason, ClientRequestMetadata metadata) {
        UserSession session = sessions.findByIdAndUserAccountId(sessionId, userId)
                .orElseThrow(() -> new InvalidRequestException("Session was not found for this user"));
        if (session.getStatus() != SessionStatus.ACTIVE) return 0;
        revokeSessionInternal(session, SessionStatus.REVOKED, reason);
        if (pushDevices != null) pushDevices.revokeAfterCommit(userId, sessionId, null, "SESSION_REVOKED");
        SecurityEventType eventType = reason != null
                && reason.startsWith("Administrator")
                ? SecurityEventType.SESSION_ADMIN_REVOKED
                : SecurityEventType.SESSION_REVOKED;
        eventService.record(userId, eventType, SecurityEventSeverity.WARNING, reason, metadata);
        return 1;
    }

    @Override @Transactional(readOnly = true)
    public SessionListResponse listSessions(UUID userId, UUID currentSessionId) {
        List<SessionResponse> responses = sessions.findAllByUserAccountIdOrderByAuthenticatedAtDesc(userId).stream()
                .map(session -> toResponse(session, currentSessionId)).toList();
        long active = responses.stream().filter(item -> item.status() == SessionStatus.ACTIVE).count();
        UserAccount user = users.findById(userId).orElseThrow(() -> new InvalidRequestException("User account not found"));
        return new SessionListResponse(active, maximumFor(user), responses);
    }

    @Override @Transactional(readOnly = true)
    public long activeSessionCount(UUID userId) { return sessions.countByUserAccountIdAndStatus(userId, SessionStatus.ACTIVE); }

    @Override @Transactional(readOnly = true)
    public void validateActiveSession(UUID userId, UUID sessionId) {
        UserSession session = sessions.findByIdAndUserAccountId(sessionId, userId)
                .orElseThrow(() -> new InvalidTokenException("Authenticated session no longer exists"));
        if (!session.isActiveAt(Instant.now())) throw new InvalidTokenException("Authenticated session is inactive");
    }

    @Override @Transactional
    public void touch(UUID sessionId) {
        sessions.findById(sessionId).ifPresent(session -> {
            Instant now = Instant.now();
            if (session.getLastActivityAt() == null || session.getLastActivityAt()
                    .plusSeconds(properties.getSessionActivityUpdateSeconds()).isBefore(now)) session.touch(now);
        });
    }

    private void replaceSameDeviceSession(
            UserAccount user,
            ClientRequestMetadata metadata) {
        if (!properties.isReplaceSameDeviceSession()
                || metadata.deviceHash() == null
                || metadata.deviceHash().isBlank()) {
            return;
        }

        List<UserSession> sameDeviceSessions =
                sessions.findAllByUserAccountIdAndDeviceHashAndStatus(
                        user.getId(),
                        metadata.deviceHash(),
                        SessionStatus.ACTIVE);
        if (sameDeviceSessions.isEmpty()) {
            return;
        }

        sameDeviceSessions.forEach(session -> revokeSessionInternal(
                session,
                SessionStatus.REVOKED,
                "Replaced by a new login from the same app installation"));
        // Flush the revocation before inserting the replacement session. This
        // is required by the partial unique index for ACTIVE user/device pairs.
        sessions.flush();
        refreshTokens.flush();
        eventService.record(
                user.getId(),
                SecurityEventType.SAME_DEVICE_SESSION_REPLACED,
                SecurityEventSeverity.INFO,
                "Previous same-device session replaced (sessions="
                        + sameDeviceSessions.size() + ")",
                metadata);
        log.info(
                "Same-device sessions replaced userId={} count={}",
                user.getId(),
                sameDeviceSessions.size());
    }

    private void enforceSessionLimit(UserAccount user, ClientRequestMetadata metadata) {
        int max = maximumFor(user);
        long active = sessions.countByUserAccountIdAndStatus(user.getId(), SessionStatus.ACTIVE);
        if (active < max) return;
        UserSession oldest = sessions.findFirstByUserAccountIdAndStatusOrderByAuthenticatedAtAsc(user.getId(), SessionStatus.ACTIVE)
                .orElseThrow(() -> new InvalidRequestException("Maximum active sessions reached"));
        if (user.isPrimeSuperAdmin()) {
            throw new InvalidRequestException("Prime super administrator already has the maximum active sessions: " + max);
        }
        revokeSessionInternal(oldest, SessionStatus.REVOKED, "Oldest session revoked because concurrent session limit was reached");
        eventService.record(user.getId(), SecurityEventType.SESSION_LIMIT_REVOKED,
                SecurityEventSeverity.WARNING,
                "Oldest session revoked to enforce concurrent session limit", metadata);
    }

    private int maximumFor(UserAccount user) {
        return Math.max(1, user.isPrimeSuperAdmin() ? properties.getMaximumPrimeAdminSessions()
                : properties.getMaximumActiveSessionsPerUser());
    }

    private SessionResponse toResponse(UserSession session, UUID current) {
        String agent = session.getUserAgent() == null ? "Unknown device" : session.getUserAgent();
        String platform = platform(agent); String type = deviceType(agent);
        return new SessionResponse(session.getId(), session.getId().equals(current), session.getLoginMethod(),
                platform + " " + type, type, platform, session.getIpAddress(), agent,
                session.getAuthenticatedAt(), session.getLastActivityAt(), session.getExpiresAt(), session.getStatus());
    }

    private String platform(String agent) {
        String value = agent.toLowerCase();
        if (value.contains("android")) return "ANDROID"; if (value.contains("iphone") || value.contains("ios")) return "IOS";
        if (value.contains("windows")) return "WINDOWS"; if (value.contains("mac")) return "MACOS";
        if (value.contains("linux")) return "LINUX"; return "UNKNOWN";
    }
    private String deviceType(String agent) {
        String value = agent.toLowerCase();
        if (value.contains("mobile") || value.contains("android") || value.contains("iphone")) return "MOBILE";
        return "DESKTOP";
    }

    private void revokeSessionInternal(UserSession session, SessionStatus status, String reason) {
        session.revoke(status, reason);
        if (revocationFeed != null) {
            revocationFeed.revoked(session.getId());
        }
        refreshTokens.findAllBySessionId(session.getId()).forEach(token -> {
            if (token.getStatus() == RefreshTokenStatus.ACTIVE || token.getStatus() == RefreshTokenStatus.ROTATED) {
                token.setStatus(RefreshTokenStatus.REVOKED); token.setRevokedAt(Instant.now()); token.setRevokeReason(reason);
            }
        });
    }

    private RawRefreshToken createRefreshToken(UUID userId, UUID sessionId, UUID familyId) {
        byte[] bytes = new byte[48]; random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken token = new RefreshToken(); token.setUserAccountId(userId); token.setSessionId(sessionId);
        token.setTokenHash(hashService.hash(raw)); token.setTokenFamilyId(familyId);
        token.setExpiresAt(Instant.now().plus(properties.getRefreshTokenDays(), ChronoUnit.DAYS));
        token = refreshTokens.save(token); return new RawRefreshToken(raw, token.getId(), token.getExpiresAt());
    }

    private void revokeFamily(UUID familyId, String reason) {
        refreshTokens.findAllByTokenFamilyId(familyId).forEach(token -> {
            token.setStatus(RefreshTokenStatus.COMPROMISED); token.setRevokedAt(Instant.now()); token.setRevokeReason(reason);
        });
    }
    private record RawRefreshToken(String raw, UUID entityId, Instant expiresAt) { }
}
