package com.tattvamedha.moms.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.dto.request.FirstLoginSetupRequest;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.entity.AccountActionToken;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.AccountActionTokenService;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Staff/administrator first login: OTP-issued setup token + new password, nothing else. */
class FirstLoginSetupServiceImplTest {
    private static final String TOKEN = "one-time-setup-token";
    private static final String PASSWORD = "Strong-Password-2026";
    private static final ClientRequestMetadata METADATA =
            new ClientRequestMetadata("10.0.0.1", null, null, "JUnit", "corr-1");

    private AccountActionTokenService actionTokens;
    private UserAccountRepository users;
    private PasswordService passwords;
    private TokenSessionService sessions;
    private FirstLoginSetupServiceImpl service;
    private UserAccount staff;

    @BeforeEach
    void setUp() {
        actionTokens = mock(AccountActionTokenService.class);
        users = mock(UserAccountRepository.class);
        passwords = mock(PasswordService.class);
        sessions = mock(TokenSessionService.class);
        service = new FirstLoginSetupServiceImpl(
                actionTokens, users, passwords, new FirstLoginSecurityPolicyServiceImpl(),
                sessions, mock(SecurityEventService.class));

        staff = new UserAccount();
        staff.setId(UUID.randomUUID());
        staff.setUserType(UserType.STAFF);
        staff.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        staff.setFirstLoginSetupRequired(true);
        staff.setPasswordLoginEnabled(false);

        AccountActionToken token = new AccountActionToken();
        token.setUserAccountId(staff.getId());
        when(actionTokens.validate(TOKEN, ActionTokenPurpose.FIRST_LOGIN_SETUP, METADATA)).thenReturn(token);
        when(users.findById(staff.getId())).thenReturn(Optional.of(staff));
    }

    @Test
    void setsPasswordActivatesAccountAndSignsIn() {
        TokenResponse tokens = mock(TokenResponse.class);
        when(sessions.create(staff, LoginMethod.FIRST_LOGIN_SETUP, METADATA)).thenReturn(tokens);

        TokenResponse result = service.complete(new FirstLoginSetupRequest(TOKEN, PASSWORD, PASSWORD), METADATA);

        assertThat(result).isSameAs(tokens);
        assertThat(staff.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(staff.isFirstLoginSetupRequired()).isFalse();
        assertThat(staff.isPasswordLoginEnabled()).isTrue();
        verify(actionTokens).consume(TOKEN, ActionTokenPurpose.FIRST_LOGIN_SETUP, METADATA);
        verify(passwords).setInitialPassword(staff, PASSWORD, staff.getId());
        verify(users).save(staff);
    }

    @Test
    void rejectsMismatchedConfirmationWithoutTouchingTheToken() {
        assertThatThrownBy(() -> service.complete(
                new FirstLoginSetupRequest(TOKEN, PASSWORD, PASSWORD + "x"), METADATA))
                .isInstanceOf(InvalidRequestException.class);

        verify(actionTokens, never()).validate(any(), any(), any());
        verify(actionTokens, never()).consume(any(), any(), any());
    }

    @Test
    void weakPasswordDoesNotConsumeTheOneTimeToken() {
        doThrow(new InvalidRequestException("Password too weak"))
                .when(passwords).validateCandidate(staff, PASSWORD);

        assertThatThrownBy(() -> service.complete(
                new FirstLoginSetupRequest(TOKEN, PASSWORD, PASSWORD), METADATA))
                .isInstanceOf(InvalidRequestException.class);

        verify(actionTokens, never()).consume(any(), any(), any());
        verify(sessions, never()).create(any(), any(), any());
        assertThat(staff.getAccountStatus()).isEqualTo(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
    }

    @Test
    void refusesAccountsThatAreAlreadyActive() {
        staff.setAccountStatus(AccountStatus.ACTIVE);
        staff.setFirstLoginSetupRequired(false);

        assertThatThrownBy(() -> service.complete(
                new FirstLoginSetupRequest(TOKEN, PASSWORD, PASSWORD), METADATA))
                .isInstanceOf(InvalidRequestException.class);

        verify(actionTokens, never()).consume(any(), any(), any());
    }
}
