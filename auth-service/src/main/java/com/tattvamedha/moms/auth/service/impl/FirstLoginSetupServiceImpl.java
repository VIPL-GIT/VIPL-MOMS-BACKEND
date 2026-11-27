package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.request.FirstLoginSetupRequest;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.entity.AccountActionToken;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.AccountActionTokenService;
import com.tattvamedha.moms.auth.service.FirstLoginSecurityPolicyService;
import com.tattvamedha.moms.auth.service.FirstLoginSetupService;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Staff/administrator first login: the user proves control of a contact with an OTP,
 * receives a short-lived one-time setup token, and uses it here to choose a password.
 * The account is then activated and signed in.
 */
@Service
public class FirstLoginSetupServiceImpl implements FirstLoginSetupService {
    private static final Logger log = LoggerFactory.getLogger(FirstLoginSetupServiceImpl.class);
    private final AccountActionTokenService actionTokens;
    private final UserAccountRepository users;
    private final PasswordService passwords;
    private final FirstLoginSecurityPolicyService firstLoginPolicy;
    private final TokenSessionService tokenService;
    private final SecurityEventService events;

    public FirstLoginSetupServiceImpl(
            AccountActionTokenService actionTokens,
            UserAccountRepository users,
            PasswordService passwords,
            FirstLoginSecurityPolicyService firstLoginPolicy,
            TokenSessionService tokenService,
            SecurityEventService events) {
        this.actionTokens = actionTokens;
        this.users = users;
        this.passwords = passwords;
        this.firstLoginPolicy = firstLoginPolicy;
        this.tokenService = tokenService;
        this.events = events;
    }

    @Override
    @Transactional
    public TokenResponse complete(FirstLoginSetupRequest request, ClientRequestMetadata metadata) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new InvalidRequestException("Password and confirmation do not match");
        }

        // Validate everything before consuming the one-time token, so a rejected password
        // (strength or history) lets the user try again with the same token.
        AccountActionToken preview = actionTokens.validate(
                request.setupToken(), ActionTokenPurpose.FIRST_LOGIN_SETUP, metadata);
        UserAccount user = users.findById(preview.getUserAccountId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        ensureSetupRequired(user);
        passwords.validateCandidate(user, request.password());

        actionTokens.consume(request.setupToken(), ActionTokenPurpose.FIRST_LOGIN_SETUP, metadata);
        if (passwords.isConfigured(user)) {
            passwords.resetPassword(user, request.password(), user.getId());
        } else {
            passwords.setInitialPassword(user, request.password(), user.getId());
        }

        user.setPasswordLoginEnabled(true);
        user.setFirstLoginSetupRequired(false);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setFailedLoginCount(0);
        user.recordSuccessfulLogin();
        users.save(user);

        events.record(user.getId(), SecurityEventType.FIRST_LOGIN_SETUP_COMPLETED,
                SecurityEventSeverity.INFO, "First-login password setup completed", metadata);
        log.info("First-login password setup completed userId={} userType={} correlationId={}",
                user.getId(), user.getUserType(), metadata.correlationId());
        return tokenService.create(user, LoginMethod.FIRST_LOGIN_SETUP, metadata);
    }

    private void ensureSetupRequired(UserAccount user) {
        if (!firstLoginPolicy.requiresPrivilegedSecureSetup(user)
                || (user.getAccountStatus() != AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                && user.getAccountStatus() != AccountStatus.PENDING_ACTIVATION)) {
            throw new InvalidRequestException("First-login password setup is not required for this account");
        }
    }
}
