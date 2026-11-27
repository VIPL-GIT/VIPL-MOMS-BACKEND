package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.ChangePasswordRequest;
import com.tattvamedha.moms.auth.dto.response.SecurityMaintenanceResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.exception.AuthenticationFailedException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.service.ProfileSecurityService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileSecurityServiceImpl implements ProfileSecurityService {
    private final UserAccountRepository users;
    private final PasswordService passwords;
    private final TokenSessionService sessions;
    private final SecurityEventService events;
    private final AuthSecurityProperties properties;

    public ProfileSecurityServiceImpl(
            UserAccountRepository users,
            PasswordService passwords,
            TokenSessionService sessions,
            SecurityEventService events,
            AuthSecurityProperties properties) {
        this.users = users;
        this.passwords = passwords;
        this.sessions = sessions;
        this.events = events;
        this.properties = properties;
    }

    @Override
    @Transactional
    public int changePassword(
            UUID userId,
            UUID currentSessionId,
            ChangePasswordRequest request,
            ClientRequestMetadata metadata) {
        UserAccount user = user(userId);
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new InvalidRequestException("New password and confirmation do not match");
        }
        if (!passwords.matches(user, request.currentPassword())) {
            throw new AuthenticationFailedException("Current password is invalid");
        }
        passwords.resetPassword(user, request.newPassword(), userId);
        int revoked = 0;
        if (request.logoutOtherDevices()) {
            revoked = sessions.revokeAllForUserExcept(
                    userId, currentSessionId, "Password changed", metadata);
        }
        events.record(userId, SecurityEventType.PASSWORD_PROFILE_CHANGED,
                SecurityEventSeverity.WARNING,
                "Password changed; other sessions revoked=" + revoked, metadata);
        return revoked;
    }

    @Override
    @Transactional(readOnly = true)
    public SecurityMaintenanceResponse maintenanceStatus(UUID userId) {
        UserAccount user = user(userId);
        Instant passwordExpiresAt = passwords.passwordExpiresAt(user);
        // An administrator-assigned password must always be replaced; an expired one only
        // when the deployment makes expiry mandatory.
        boolean passwordRequired = passwords.isChangeForced(user)
                || (properties.isPasswordChangeMandatory() && passwords.isPasswordChangeRequired(user));
        return new SecurityMaintenanceResponse(
                passwordRequired,
                passwordExpiresAt,
                properties.getPasswordExpiryDays(),
                Instant.now());
    }

    private UserAccount user(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
