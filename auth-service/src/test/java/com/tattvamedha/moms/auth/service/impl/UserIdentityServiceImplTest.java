package com.tattvamedha.moms.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.LoginIdentifierType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ContactNotVerifiedException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.service.ResolvedUserIdentity;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserIdentityServiceImplTest {
    @Mock
    private UserAccountRepository users;
    private UserIdentityServiceImpl service;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        service = new UserIdentityServiceImpl(users);
        account = new UserAccount();
        account.setUsername("consumer.one");
        account.setNormalizedUsername("consumer.one");
        account.setEmail("consumer@example.com");
        account.setNormalizedEmail("consumer@example.com");
        account.setMobileNumber("+919876543210");
        account.setNormalizedMobile("+919876543210");
        account.setUserType(UserType.HEALTHCARE_USER_CONSUMER);
    }

    @Test
    void rejectsUnverifiedEmailIdentifier() {
        when(users.findByNormalizedEmail("consumer@example.com"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer@example.com");
        assertThat(identity.identifierType()).isEqualTo(LoginIdentifierType.EMAIL);
        assertThatThrownBy(() -> service.ensureIdentifierVerified(identity))
                .isInstanceOf(ContactNotVerifiedException.class);
    }

    @Test
    void acceptsVerifiedEmailIdentifierAndForcesEmailChannel() {
        account.setEmailVerified(true);
        when(users.findByNormalizedEmail("consumer@example.com"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer@example.com");
        assertThat(service.resolveOtpChannel(identity, null, false))
                .isEqualTo(DeliveryChannel.EMAIL);
    }

    @Test
    void rejectsUnverifiedMobileIdentifier() {
        when(users.findByNormalizedMobile("+919876543210"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("+91 98765-43210");
        assertThat(identity.identifierType()).isEqualTo(LoginIdentifierType.MOBILE);
        assertThatThrownBy(() -> service.ensureIdentifierVerified(identity))
                .isInstanceOf(ContactNotVerifiedException.class);
    }

    @Test
    void usernameDefaultsToVerifiedMobileBeforeEmail() {
        account.setMobileVerified(true);
        account.setEmailVerified(true);
        when(users.findByNormalizedUsername("consumer.one"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer.one");
        assertThat(service.resolveOtpChannel(identity, null, false))
                .isEqualTo(DeliveryChannel.SMS);
    }

    @Test
    void usernameFallsBackToVerifiedEmail() {
        account.setEmailVerified(true);
        when(users.findByNormalizedUsername("consumer.one"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer.one");
        assertThat(service.resolveOtpChannel(identity, null, false))
                .isEqualTo(DeliveryChannel.EMAIL);
    }

    @Test
    void usernameRejectsRequestedUnverifiedEmail() {
        account.setMobileVerified(true);
        when(users.findByNormalizedUsername("consumer.one"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer.one");
        assertThatThrownBy(() -> service.resolveOtpChannel(
                identity, DeliveryChannel.EMAIL, false))
                .isInstanceOf(ContactNotVerifiedException.class);
    }

    @Test
    void usernameFailsWhenNoVerifiedContactExists() {
        when(users.findByNormalizedUsername("consumer.one"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer.one");
        assertThatThrownBy(() -> service.resolveOtpChannel(identity, null, false))
                .isInstanceOf(ContactNotVerifiedException.class);
    }
}
