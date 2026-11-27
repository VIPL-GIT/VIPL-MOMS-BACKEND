package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.response.SessionListResponse;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface TokenSessionService {
    TokenResponse create(UserAccount user, LoginMethod method, ClientRequestMetadata metadata);
    TokenResponse refresh(String rawRefreshToken, ClientRequestMetadata metadata);
    /**
     * After the user has just proven their password again: marks the current session as freshly authenticated and
     * returns a new access token for it (the refresh token is unchanged). Lets a sensitive action that needs
     * "recent authentication" continue without signing out.
     */
    TokenResponse reauthenticated(UserAccount user, java.util.UUID sessionId, ClientRequestMetadata metadata);
    void logout(String rawRefreshToken, ClientRequestMetadata metadata);
    void revokeAllForUser(UUID userId, String reason, ClientRequestMetadata metadata);
    int revokeAllForUserExcept(UUID userId, UUID retainedSessionId, String reason, ClientRequestMetadata metadata);
    int revokeSession(UUID userId, UUID sessionId, String reason, ClientRequestMetadata metadata);
    SessionListResponse listSessions(UUID userId, UUID currentSessionId);
    long activeSessionCount(UUID userId);
    void validateActiveSession(UUID userId, UUID sessionId);
    void touch(UUID sessionId);
}
