package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.entity.*;
import com.tattvamedha.moms.auth.entity.enums.*;
import com.tattvamedha.moms.auth.exception.*;
import com.tattvamedha.moms.auth.repository.*;
import com.tattvamedha.moms.auth.security.*;
import com.tattvamedha.moms.auth.service.*;
import com.tattvamedha.moms.auth.service.gateway.OtpDeliveryGateway;
import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationServiceImpl implements AuthenticationService {
    private static final Logger log = LoggerFactory.getLogger(AuthenticationServiceImpl.class);
    static final String FIRST_LOGIN_SETUP_ENDPOINT = "/api/v1/auth/first-login/setup";
    private final UserIdentityService identities;
    private final UserAccountRepository users;
    private final OtpChallengeRepository otpChallenges;
    private final LoginAttemptRepository loginAttempts;
    private final SecureHashService hashService;
    private final OtpDeliveryGateway otpGateway;
    private final PasswordService passwordService;
    private final AccountActionTokenService actionTokens;
    private final FirstLoginSecurityPolicyService firstLoginPolicy;
    private final TokenSessionService tokenService;
    private final SecurityEventService events;
    private final AuthSecurityProperties properties;
    private final SecureRandom random = new SecureRandom();

    public AuthenticationServiceImpl(
            UserIdentityService identities,
            UserAccountRepository users,
            OtpChallengeRepository otpChallenges,
            LoginAttemptRepository loginAttempts,
            SecureHashService hashService,
            OtpDeliveryGateway otpGateway,
            PasswordService passwordService,
            AccountActionTokenService actionTokens,
            FirstLoginSecurityPolicyService firstLoginPolicy,
            TokenSessionService tokenService,
            SecurityEventService events,
            AuthSecurityProperties properties) {
        this.identities = identities;
        this.users = users;
        this.otpChallenges = otpChallenges;
        this.loginAttempts = loginAttempts;
        this.hashService = hashService;
        this.otpGateway = otpGateway;
        this.passwordService = passwordService;
        this.actionTokens = actionTokens;
        this.firstLoginPolicy = firstLoginPolicy;
        this.tokenService = tokenService;
        this.events = events;
        this.properties = properties;
    }

    @Override
    @Transactional
    public LoginOtpChallengeResponse requestOtp(RequestOtpRequest request, ClientRequestMetadata metadata) {
        ResolvedUserIdentity identity = identities.resolve(request.identifier());
        UserAccount user = identity.user();
        identities.ensureOtpLoginAllowed(user);
        if (!user.isOtpLoginEnabled()) {
            throw new AuthenticationFailedException("OTP login is not enabled for this account");
        }
        boolean privilegedSetupRequired =
                firstLoginPolicy.requiresPrivilegedSecureSetup(user);
        OtpPurpose purpose = privilegedSetupRequired
                ? (user.getUserType() == UserType.STAFF
                        ? OtpPurpose.STAFF_ACTIVATION
                        : OtpPurpose.FIRST_LOGIN_SETUP)
                : OtpPurpose.LOGIN;
        // An OTP requested with an email or mobile number goes to that same contact, so entering it proves
        // control of the contact and verifies it. This lets a user whose contact was entered by an administrator
        // (and whose password an administrator set) verify it simply by signing in with OTP once.
        boolean identifierIsContact = identity.identifierType() == LoginIdentifierType.EMAIL
                || identity.identifierType() == LoginIdentifierType.MOBILE;
        DeliveryChannel channel = identities.resolveOtpChannel(
                identity, request.channel(), purpose == OtpPurpose.STAFF_ACTIVATION || identifierIsContact);
        OtpChallengeResponse challenge = issueOtp(user, channel, purpose, metadata);
        boolean setupRequired = purpose == OtpPurpose.FIRST_LOGIN_SETUP
                || purpose == OtpPurpose.STAFF_ACTIVATION;
        return new LoginOtpChallengeResponse(
                challenge.challengeId(),
                challenge.expiresAt(),
                challenge.destinationMasked(),
                channel,
                purpose,
                setupRequired,
                setupRequired
                        ? "VERIFY_OTP_THEN_SET_PASSWORD"
                        : "VERIFY_OTP_TO_AUTHENTICATE",
                setupRequired ? FIRST_LOGIN_SETUP_ENDPOINT : null);
    }

    @Override
    @Transactional(noRollbackFor = OtpValidationException.class)
    public AuthenticationResultResponse verifyOtp(
            VerifyOtpRequest request, ClientRequestMetadata metadata) {
        log.info("OTP verification started challengeId={} correlationId={}",
                request.challengeId(), metadata.correlationId());
        OtpChallenge challenge = otpChallenges.findByIdForVerification(request.challengeId())
                .orElseThrow(() -> new OtpValidationException("OTP challenge is invalid"));
        if (challenge.getPurpose() != OtpPurpose.LOGIN
                && challenge.getPurpose() != OtpPurpose.FIRST_LOGIN_SETUP
                && challenge.getPurpose() != OtpPurpose.STAFF_ACTIVATION) {
            throw new OtpValidationException(
                    "OTP challenge is not valid for login authentication");
        }
        UserAccount user = verifyOtpChallenge(challenge, request.otp(), metadata);
        // A correct OTP proves control of the contact it was sent to.
        markVerifiedContact(user, challenge.getChannel());
        boolean privilegedSetupRequired =
                firstLoginPolicy.requiresPrivilegedSecureSetup(user);
        if (privilegedSetupRequired
                && (challenge.getPurpose() == OtpPurpose.FIRST_LOGIN_SETUP
                || challenge.getPurpose() == OtpPurpose.STAFF_ACTIVATION
                || user.isFirstLoginSetupRequired())) {
            user.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
            user.setFailedLoginCount(0);
            users.save(user);
            AccountActionTokenService.IssuedActionToken setup = actionTokens.issue(
                    user.getId(), ActionTokenPurpose.FIRST_LOGIN_SETUP, metadata);
            log.info("First-login password setup authorized userId={} challengeId={} expiresAt={} correlationId={}",
                    user.getId(), challenge.getId(), setup.expiresAt(), metadata.correlationId());
            events.record(user.getId(), SecurityEventType.FIRST_LOGIN_SETUP_TOKEN_ISSUED,
                    SecurityEventSeverity.INFO, "First-login setup token issued after OTP verification", metadata);
            return new AuthenticationResultResponse(
                    user.getId(),
                    user.getUserType(),
                    true,
                    setup.rawToken(),
                    setup.expiresAt(),
                    null,
                    "SET_PASSWORD",
                    FIRST_LOGIN_SETUP_ENDPOINT);
        }

        // Older consumer rows created before the consumer/password onboarding
        // split can still carry FIRST_LOGIN_SETUP_REQUIRED. Consumers must not
        // enter the staff first-login password setup. A verified OTP activates
        // the legacy consumer account so it can continue with normal mobile
        // authentication; new registrations already create an ACTIVE account
        // with a password.
        if (user.getUserType() == UserType.HEALTHCARE_USER_CONSUMER
                && user.isFirstLoginSetupRequired()) {
            user.setFirstLoginSetupRequired(false);
            user.setAccountStatus(AccountStatus.ACTIVE);
            user.setFailedLoginCount(0);
            users.save(user);
            log.info(
                    "Legacy healthcare-consumer first-login flag cleared after verified OTP userId={} correlationId={}",
                    user.getId(), metadata.correlationId());
        }

        identities.ensureActiveLoginAllowed(user);
        user.recordSuccessfulLogin();
        users.save(user);
        recordSuccess(user, LoginMethod.OTP, metadata);
        events.record(user.getId(), SecurityEventType.OTP_VERIFIED,
                SecurityEventSeverity.INFO, "OTP login verified", metadata);
        TokenResponse tokens = tokenService.create(user, LoginMethod.OTP, metadata);
        return new AuthenticationResultResponse(
                user.getId(), user.getUserType(), false, null, null, tokens,
                "AUTHENTICATED", null);
    }

    @Override
    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public TokenResponse loginWithPassword(
            PasswordLoginRequest request, ClientRequestMetadata metadata) {
        ResolvedUserIdentity identity = identities.resolve(request.identifier());
        UserAccount user = identity.user();
        identities.ensureActiveLoginAllowed(user);
        if (!user.isPasswordLoginEnabled()) {
            throw new AuthenticationFailedException("Password login is not enabled for this account");
        }
        boolean passwordMatches = passwordService.matches(user, request.password());
        if (passwordMatches) {
            // Checked only after the password is proven, so the answer never reveals to a stranger whether an
            // email or mobile number belongs to an account.
            identities.ensureIdentifierVerified(identity);
        }
        if (!passwordMatches) {
            user.recordFailedLogin(properties.getMaximumLoginFailures(), properties.getAccountLockMinutes());
            users.save(user);
            recordFailure(user, LoginMethod.PASSWORD, LoginFailureReason.INVALID_PASSWORD,
                    metadata, "Invalid password");
            events.record(user.getId(), SecurityEventType.PASSWORD_LOGIN_FAILED,
                    SecurityEventSeverity.WARNING, "Password login failed", metadata);
            throw new AuthenticationFailedException("Authentication failed");
        }
        user.recordSuccessfulLogin();
        users.save(user);
        recordSuccess(user, LoginMethod.PASSWORD, metadata);
        events.record(user.getId(), SecurityEventType.PASSWORD_LOGIN_SUCCEEDED,
                SecurityEventSeverity.INFO, "Password login succeeded", metadata);
        return tokenService.create(user, LoginMethod.PASSWORD, metadata);
    }

    @Override
    @Transactional
    public OtpChallengeResponse requestPasswordResetOtp(
            PasswordResetOtpRequest request, ClientRequestMetadata metadata) {
        ResolvedUserIdentity identity = identities.resolve(request.identifier());
        identities.ensureIdentifierVerified(identity);
        UserAccount user = identity.user();
        identities.ensurePasswordRecoveryAllowed(user);
        if (!user.isPasswordLoginEnabled()) {
            throw new InvalidRequestException("Password login is not configured for this account");
        }
        DeliveryChannel channel = identities.resolveOtpChannel(identity, request.channel(), false);
        OtpChallengeResponse response = issueOtp(
                user, channel, OtpPurpose.PASSWORD_RESET, metadata);
        events.record(user.getId(), SecurityEventType.PASSWORD_RESET_OTP_REQUESTED,
                SecurityEventSeverity.INFO, "Password reset OTP requested", metadata);
        return response;
    }

    @Override
    @Transactional(noRollbackFor = OtpValidationException.class)
    public AccountActionTokenResponse verifyPasswordResetOtp(
            VerifyPasswordResetOtpRequest request, ClientRequestMetadata metadata) {
        OtpChallenge challenge = otpChallenges.findById(request.challengeId())
                .orElseThrow(() -> new OtpValidationException("Password reset OTP challenge is invalid"));
        if (challenge.getPurpose() != OtpPurpose.PASSWORD_RESET) {
            throw new OtpValidationException("OTP challenge is not valid for password reset");
        }
        UserAccount user = verifyOtpChallenge(challenge, request.otp(), metadata);
        identities.ensurePasswordRecoveryAllowed(user);
        AccountActionTokenService.IssuedActionToken reset = actionTokens.issue(
                user.getId(), ActionTokenPurpose.PASSWORD_RESET, metadata);
        return new AccountActionTokenResponse(
                user.getId(), reset.rawToken(), reset.expiresAt(),
                ActionTokenPurpose.PASSWORD_RESET.name(), "SUBMIT_NEW_PASSWORD");
    }

    @Override
    @Transactional
    public void completePasswordReset(
            CompletePasswordResetRequest request, ClientRequestMetadata metadata) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new InvalidRequestException("Password and confirmation do not match");
        }
        // Validate before consuming the one-time token so a rejected password
        // (strength or reuse) lets the user try again with the same token.
        AccountActionToken preview = actionTokens.validate(
                request.resetToken(), ActionTokenPurpose.PASSWORD_RESET, metadata);
        UserAccount user = users.findById(preview.getUserAccountId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        identities.ensurePasswordRecoveryAllowed(user);
        passwordService.validateCandidate(user, request.newPassword());
        actionTokens.consume(request.resetToken(), ActionTokenPurpose.PASSWORD_RESET, metadata);
        passwordService.resetPassword(user, request.newPassword(), user.getId());
        if (user.getAccountStatus() == AccountStatus.LOCKED) {
            user.setAccountStatus(AccountStatus.ACTIVE);
        }
        user.setLockedUntil(null);
        user.setFailedLoginCount(0);
        users.save(user);
        tokenService.revokeAllForUser(user.getId(), "Password reset completed", metadata);
        events.record(user.getId(), SecurityEventType.PASSWORD_RESET_COMPLETED,
                SecurityEventSeverity.WARNING, "Password reset completed", metadata);
        log.warn("Password reset completed userId={}", user.getId());
    }

    @Override
    public TokenResponse refresh(RefreshTokenRequest request, ClientRequestMetadata metadata) {
        return tokenService.refresh(request.refreshToken(), metadata);
    }

    @Override
    public void logout(LogoutRequest request, ClientRequestMetadata metadata) {
        tokenService.logout(request.refreshToken(), metadata);
    }

    private OtpChallengeResponse issueOtp(
            UserAccount user, DeliveryChannel channel, OtpPurpose purpose,
            ClientRequestMetadata metadata) {
        Instant windowStart = Instant.now().minusSeconds(properties.getOtpRequestWindowSeconds());
        long recentRequests = otpChallenges.countByUserAccountIdAndIssuedAtAfter(user.getId(), windowStart);
        if (recentRequests >= properties.getOtpMaximumRequestsPerWindow()) {
            log.warn("OTP request rate limit reached userId={} purpose={} ip={}",
                    user.getId(), purpose, metadata.ipAddress());
            throw new RateLimitExceededException("Too many OTP requests. Try again later");
        }
        String destination = destination(user, channel);
        List<OtpChallenge> open = otpChallenges.findAllByUserAccountIdAndStatus(
                user.getId(), ChallengeStatus.PENDING);
        open.forEach(existing -> existing.setStatus(ChallengeStatus.CANCELLED));
        String otp = generateOtp();
        Instant now = Instant.now();
        OtpChallenge challenge = new OtpChallenge();
        challenge.setUserAccountId(user.getId());
        challenge.setChannel(channel);
        challenge.setPurpose(purpose);
        challenge.setDestinationMasked(MaskingUtils.mask(destination));
        challenge.setDestinationHash(hashService.hash(destination));
        challenge.setCodeHash(hashService.hash(otp));
        challenge.setIssuedAt(now);
        challenge.setExpiresAt(now.plusSeconds(properties.getOtpTtlSeconds()));
        challenge.setMaximumAttempts(properties.getOtpMaximumAttempts());
        challenge.setStatus(ChallengeStatus.PENDING);
        challenge.setRequestIp(metadata.ipAddress());
        challenge.setDeviceHash(metadata.deviceHash());
        challenge = otpChallenges.save(challenge);
        otpGateway.send(new OtpDeliveryCommand(
                challenge.getId(),
                user.getId(),
                user.getOrganizationId(),
                user.getPrimaryHospitalId(),
                purpose,
                channel,
                destination,
                user.getDisplayName(),
                otp,
                properties.getOtpTtlSeconds(),
                "en-IN"));
        events.record(user.getId(), SecurityEventType.OTP_REQUESTED,
                SecurityEventSeverity.INFO, purpose + " OTP requested", metadata);
        log.info("OTP challenge issued userId={} challengeId={} purpose={} channel={}",
                user.getId(), challenge.getId(), purpose, channel);
        return new OtpChallengeResponse(
                challenge.getId(), challenge.getExpiresAt(), challenge.getDestinationMasked());
    }

    private UserAccount verifyOtpChallenge(
            OtpChallenge challenge, String otp, ClientRequestMetadata metadata) {
        UserAccount user = users.findById(challenge.getUserAccountId())
                .orElseThrow(() -> new AuthenticationFailedException("Authentication failed"));
        if (challenge.getPurpose() == OtpPurpose.PASSWORD_RESET) {
            identities.ensurePasswordRecoveryAllowed(user);
        } else {
            identities.ensureOtpLoginAllowed(user);
        }
        String currentDestination = identities.destination(user, challenge.getChannel());
        if (challenge.getDestinationHash() != null
                && !hashService.matches(currentDestination, challenge.getDestinationHash())) {
            challenge.setStatus(ChallengeStatus.FAILED);
            throw new OtpValidationException(
                    "OTP destination changed after the request. Request a new OTP");
        }
        Instant now = Instant.now();
        if (challenge.getStatus() != ChallengeStatus.PENDING) {
            log.warn("OTP verification rejected because challenge is no longer pending challengeId={} userId={} status={} correlationId={}",
                    challenge.getId(), user.getId(), challenge.getStatus(), metadata.correlationId());
            throw new OtpValidationException("OTP challenge has already been used. Request a new OTP");
        }
        if (challenge.isExpired(now)) {
            challenge.setStatus(ChallengeStatus.EXPIRED);
            recordFailure(user, LoginMethod.OTP, LoginFailureReason.OTP_EXPIRED,
                    metadata, "OTP expired");
            log.warn("OTP expired challengeId={} userId={} expiresAt={} correlationId={}",
                    challenge.getId(), user.getId(), challenge.getExpiresAt(), metadata.correlationId());
            throw new OtpValidationException("OTP has expired");
        }
        challenge.incrementAttempt();
        if (challenge.getAttemptCount() > challenge.getMaximumAttempts()) {
            challenge.setStatus(ChallengeStatus.FAILED);
            recordFailure(user, LoginMethod.OTP, LoginFailureReason.TOO_MANY_ATTEMPTS,
                    metadata, "OTP attempts exceeded");
            throw new OtpValidationException("OTP attempt limit exceeded");
        }
        if (!hashService.matches(otp, challenge.getCodeHash())) {
            if (challenge.getAttemptCount() >= challenge.getMaximumAttempts()) {
                challenge.setStatus(ChallengeStatus.FAILED);
            }
            user.recordFailedLogin(properties.getMaximumLoginFailures(), properties.getAccountLockMinutes());
            users.save(user);
            recordFailure(user, LoginMethod.OTP, LoginFailureReason.INVALID_OTP,
                    metadata, "Invalid OTP");
            throw new OtpValidationException("OTP is invalid");
        }
        challenge.setStatus(ChallengeStatus.VERIFIED);
        challenge.setVerifiedAt(now);
        log.info("OTP verification succeeded challengeId={} userId={} purpose={} correlationId={}",
                challenge.getId(), user.getId(), challenge.getPurpose(), metadata.correlationId());
        return user;
    }

    private void markVerifiedContact(UserAccount user, DeliveryChannel channel) {
        Instant now = Instant.now();
        if (channel == DeliveryChannel.EMAIL) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(now);
        } else if (channel == DeliveryChannel.SMS) {
            user.setMobileVerified(true);
            user.setMobileVerifiedAt(now);
        }
        users.save(user);
    }

    private String destination(UserAccount user, DeliveryChannel channel) {
        return identities.destination(user, channel);
    }

    private void recordSuccess(UserAccount user, LoginMethod method, ClientRequestMetadata metadata) {
        LoginAttempt attempt = new LoginAttempt();
        attempt.setUserAccountId(user.getId());
        attempt.setLoginIdentifier(user.getUsername());
        attempt.setLoginMethod(method);
        attempt.setSuccessful(true);
        attempt.setIpAddress(metadata.ipAddress());
        attempt.setDeviceHash(metadata.deviceHash());
        attempt.setCorrelationId(metadata.correlationId());
        loginAttempts.save(attempt);
        events.record(user.getId(), SecurityEventType.LOGIN_SUCCEEDED,
                SecurityEventSeverity.INFO, "Login succeeded using " + method, metadata);
    }

    private void recordFailure(
            UserAccount user, LoginMethod method, LoginFailureReason reason,
            ClientRequestMetadata metadata, String description) {
        LoginAttempt attempt = new LoginAttempt();
        attempt.setUserAccountId(user.getId());
        attempt.setLoginIdentifier(user.getUsername());
        attempt.setLoginMethod(method);
        attempt.setSuccessful(false);
        attempt.setFailureReason(reason);
        attempt.setIpAddress(metadata.ipAddress());
        attempt.setDeviceHash(metadata.deviceHash());
        attempt.setCorrelationId(metadata.correlationId());
        loginAttempts.save(attempt);
        events.record(user.getId(), SecurityEventType.LOGIN_FAILED,
                SecurityEventSeverity.WARNING, description, metadata);
    }

    private String generateOtp() {
        int bound = (int) Math.pow(10, properties.getOtpLength());
        return String.format("%0" + properties.getOtpLength() + "d", random.nextInt(bound));
    }
}
