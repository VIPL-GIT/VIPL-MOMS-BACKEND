package com.tattvamedha.moms.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.request.VerifyOtpRequest;
import com.tattvamedha.moms.auth.dto.response.AuthenticationResultResponse;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.entity.OtpChallenge;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.ChallengeStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.repository.LoginAttemptRepository;
import com.tattvamedha.moms.auth.repository.OtpChallengeRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.AccountActionTokenService;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import com.tattvamedha.moms.auth.service.UserIdentityService;
import com.tattvamedha.moms.auth.service.gateway.OtpDeliveryGateway;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** OTP verification either signs the user in or hands staff a one-time token to set a password. */
class AuthenticationServiceImplOtpFlowTest {
    private static final String OTP = "123456";

    private UserAccountRepository users;
    private OtpChallengeRepository otpChallenges;
    private SecureHashService hashes;
    private AccountActionTokenService actionTokens;
    private TokenSessionService sessions;
    private UserIdentityService identities;
    private AuthenticationServiceImpl service;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        otpChallenges = mock(OtpChallengeRepository.class);
        hashes = mock(SecureHashService.class);
        actionTokens = mock(AccountActionTokenService.class);
        sessions = mock(TokenSessionService.class);
        identities = mock(UserIdentityService.class);
        service = new AuthenticationServiceImpl(
                identities, users, otpChallenges, mock(LoginAttemptRepository.class), hashes,
                mock(OtpDeliveryGateway.class), mock(PasswordService.class), actionTokens,
                new FirstLoginSecurityPolicyServiceImpl(), sessions, mock(SecurityEventService.class),
                new AuthSecurityProperties());
        when(hashes.matches(OTP, "otp-hash")).thenReturn(true);
    }

    @Test
    void staffFirstLoginReturnsSetPasswordStepWithoutCreatingASession() {
        UserAccount staff = user(UserType.STAFF, true, AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        OtpChallenge challenge = challenge(staff, OtpPurpose.STAFF_ACTIVATION, "device-A");
        Instant expiresAt = Instant.now().plusSeconds(600);
        when(actionTokens.issue(eq(staff.getId()), eq(ActionTokenPurpose.FIRST_LOGIN_SETUP), any()))
                .thenReturn(new AccountActionTokenService.IssuedActionToken(UUID.randomUUID(), "setup-token", expiresAt));

        AuthenticationResultResponse result = service.verifyOtp(
                new VerifyOtpRequest(challenge.getId(), OTP), metadata("device-A"));

        assertThat(result.firstLoginSetupRequired()).isTrue();
        assertThat(result.nextStep()).isEqualTo("SET_PASSWORD");
        assertThat(result.setupToken()).isEqualTo("setup-token");
        assertThat(result.setupTokenExpiresAt()).isEqualTo(expiresAt);
        assertThat(result.setupEndpoint()).isEqualTo("/api/v1/auth/first-login/setup");
        assertThat(result.tokens()).isNull();
        verify(sessions, never()).create(any(), any(), any());
    }

    @Test
    void activeUserIsSignedInAndOtpIsNotBoundToTheRequestingDevice() {
        UserAccount active = user(UserType.HEALTHCARE_USER_CONSUMER, false, AccountStatus.ACTIVE);
        OtpChallenge challenge = challenge(active, OtpPurpose.LOGIN, "phone-1");
        TokenResponse tokens = mock(TokenResponse.class);
        when(sessions.create(eq(active), eq(LoginMethod.OTP), any())).thenReturn(tokens);

        // Verified from a different device than the one that requested the OTP.
        AuthenticationResultResponse result = service.verifyOtp(
                new VerifyOtpRequest(challenge.getId(), OTP), metadata("laptop-2"));

        assertThat(result.firstLoginSetupRequired()).isFalse();
        assertThat(result.nextStep()).isEqualTo("AUTHENTICATED");
        assertThat(result.tokens()).isSameAs(tokens);
        assertThat(challenge.getStatus()).isEqualTo(ChallengeStatus.VERIFIED);
    }

    private UserAccount user(UserType type, boolean setupRequired, AccountStatus status) {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setUsername("user-" + type);
        user.setUserType(type);
        user.setFirstLoginSetupRequired(setupRequired);
        user.setAccountStatus(status);
        user.setOtpLoginEnabled(true);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(identities.destination(eq(user), any())).thenReturn("+919999999999");
        return user;
    }

    private OtpChallenge challenge(UserAccount user, OtpPurpose purpose, String deviceHash) {
        OtpChallenge challenge = new OtpChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setUserAccountId(user.getId());
        challenge.setPurpose(purpose);
        challenge.setChannel(DeliveryChannel.SMS);
        challenge.setCodeHash("otp-hash");
        challenge.setStatus(ChallengeStatus.PENDING);
        challenge.setMaximumAttempts(5);
        challenge.setExpiresAt(Instant.now().plusSeconds(300));
        challenge.setDeviceHash(deviceHash);
        when(otpChallenges.findByIdForVerification(challenge.getId())).thenReturn(Optional.of(challenge));
        return challenge;
    }

    private static ClientRequestMetadata metadata(String deviceHash) {
        return new ClientRequestMetadata("10.0.0.1", deviceHash, deviceHash, "JUnit", "corr-1");
    }
}
