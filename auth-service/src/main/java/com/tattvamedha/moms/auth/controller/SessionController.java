package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.response.SessionListResponse;
import com.tattvamedha.moms.auth.dto.response.SessionOperationResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadataResolver;
import com.tattvamedha.moms.auth.security.ControllerSecurity;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class SessionController {
    private final TokenSessionService sessions;
    private final ClientRequestMetadataResolver metadata;
    private final AuthSecurityProperties properties;
    private final com.tattvamedha.moms.auth.repository.UserAccountRepository users;
    private final com.tattvamedha.moms.auth.service.PasswordService passwords;
    public SessionController(TokenSessionService sessions, ClientRequestMetadataResolver metadata,
            AuthSecurityProperties properties, com.tattvamedha.moms.auth.repository.UserAccountRepository users,
            com.tattvamedha.moms.auth.service.PasswordService passwords) {
        this.sessions=sessions; this.metadata=metadata; this.properties=properties; this.users=users; this.passwords=passwords; }

    public record ReauthenticateRequest(@jakarta.validation.constraints.NotBlank(message = "Enter your password") String password) { }

    /**
     * Confirms the signed-in person's password again for a sensitive action ("recent authentication required").
     * A wrong password is a 400, not a 401, so the client does not treat it as a lost session; repeated failures
     * lock the account like normal sign-in.
     */
    @PostMapping("/reauthenticate")
    @org.springframework.transaction.annotation.Transactional(noRollbackFor = com.tattvamedha.moms.auth.exception.InvalidRequestException.class)
    public com.tattvamedha.moms.auth.dto.response.TokenResponse reauthenticate(
            @jakarta.validation.Valid @RequestBody ReauthenticateRequest body, Authentication authentication, HttpServletRequest request) {
        var user = users.findById(ControllerSecurity.actorId(authentication))
                .orElseThrow(() -> new com.tattvamedha.moms.auth.exception.InvalidRequestException("Your account could not be found."));
        if (!user.isPasswordLoginEnabled() || !passwords.matches(user, body.password())) {
            user.recordFailedLogin(properties.getMaximumLoginFailures(), properties.getAccountLockMinutes());
            users.save(user);
            throw new com.tattvamedha.moms.auth.exception.InvalidRequestException("The password is not correct.");
        }
        return sessions.reauthenticated(user, ControllerSecurity.sessionId(authentication), metadata.resolve(request));
    }

    @GetMapping("/sessions")
    public SessionListResponse list(Authentication authentication) {
        return sessions.listSessions(ControllerSecurity.actorId(authentication), ControllerSecurity.sessionId(authentication));
    }
    /**
     * 204 while the caller's session is active. SessionValidationFilter has already rejected a revoked or
     * expired session with 401 before this runs. Used by the API gateway to stop revoked access tokens at
     * every service, not only at auth-service.
     */
    @GetMapping("/sessions/current/validate")
    public org.springframework.http.ResponseEntity<Void> validateCurrent() {
        return org.springframework.http.ResponseEntity.noContent().build();
    }
    @GetMapping("/sessions/count")
    public SessionOperationResponse count(Authentication authentication) {
        long count = sessions.activeSessionCount(ControllerSecurity.actorId(authentication));
        return new SessionOperationResponse("COUNT", (int)count, "Active sessions: " + count, Instant.now());
    }
    @DeleteMapping("/sessions/{sessionId}")
    public SessionOperationResponse revoke(@PathVariable UUID sessionId, Authentication authentication,
            HttpServletRequest request) {
        UUID actor = ControllerSecurity.actorId(authentication);
        int count = sessions.revokeSession(actor, sessionId, "User revoked selected session", metadata.resolve(request));
        return new SessionOperationResponse("LOGOUT_SESSION", count, "Selected session logged out", Instant.now());
    }
    @PostMapping("/logout-other-devices")
    public SessionOperationResponse logoutOthers(Authentication authentication, HttpServletRequest request) {
        ControllerSecurity.requireRecentAuthentication(authentication, properties.getRecentAuthenticationMinutes());
        int count = sessions.revokeAllForUserExcept(ControllerSecurity.actorId(authentication),
                ControllerSecurity.sessionId(authentication), "User logged out other devices", metadata.resolve(request));
        return new SessionOperationResponse("LOGOUT_OTHER_DEVICES", count, "Other devices logged out", Instant.now());
    }
    @PostMapping("/logout-all")
    public SessionOperationResponse logoutAll(Authentication authentication, HttpServletRequest request) {
        ControllerSecurity.requireRecentAuthentication(authentication, properties.getRecentAuthenticationMinutes());
        UUID actor = ControllerSecurity.actorId(authentication);
        int count = (int)sessions.activeSessionCount(actor);
        sessions.revokeAllForUser(actor, "User logged out all devices", metadata.resolve(request));
        return new SessionOperationResponse("LOGOUT_ALL", count, "Logged out from all devices", Instant.now());
    }
}
