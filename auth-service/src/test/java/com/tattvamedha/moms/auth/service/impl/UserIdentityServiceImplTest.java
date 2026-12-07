package com.tattvamedha.moms.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountKind;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.LoginIdentifierType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ContactNotVerifiedException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.SignInChannelPolicy;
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
    @Mock
    private SignInChannelPolicy channels;
    private UserIdentityServiceImpl service;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        service = new UserIdentityServiceImpl(users, channels);
        org.mockito.Mockito.lenient().when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.PATIENT_APP);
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
        when(users.findByEmail(AccountKind.PATIENT, "consumer@example.com"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer@example.com");
        assertThat(identity.identifierType()).isEqualTo(LoginIdentifierType.EMAIL);
        assertThatThrownBy(() -> service.ensureIdentifierVerified(identity))
                .isInstanceOf(ContactNotVerifiedException.class);
    }

    @Test
    void acceptsVerifiedEmailIdentifierAndForcesEmailChannel() {
        account.setEmailVerified(true);
        when(users.findByEmail(AccountKind.PATIENT, "consumer@example.com"))
                .thenReturn(Optional.of(account));
        ResolvedUserIdentity identity = service.resolve("consumer@example.com");
        assertThat(service.resolveOtpChannel(identity, null, false))
                .isEqualTo(DeliveryChannel.EMAIL);
    }

    @Test
    void rejectsUnverifiedMobileIdentifier() {
        when(users.findByMobile(AccountKind.PATIENT, "+919876543210"))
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

    @Test
    void samePhoneFindsTheStaffAccountFromThePortalAndThePatientAccountFromTheApp() {
        UserAccount staff = new UserAccount();
        staff.setUsername("dr.one");
        staff.setUserType(UserType.STAFF);
        when(users.findByMobile(AccountKind.WORKFORCE, "+919876543210")).thenReturn(Optional.of(staff));
        when(users.findByMobile(AccountKind.PATIENT, "+919876543210")).thenReturn(Optional.of(account));

        when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.WEB_PORTAL);
        assertThat(service.resolve("+919876543210").user()).isSameAs(staff);
        when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.STAFF_APP);
        assertThat(service.resolve("+919876543210").user()).isSameAs(staff);
        when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.PATIENT_APP);
        assertThat(service.resolve("+919876543210").user()).isSameAs(account);
    }

    @Test
    void callerWithoutAppNameGetsStaffAccountFirstThenPatientAccount() {
        when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.UNSPECIFIED);
        when(users.findByEmail(AccountKind.WORKFORCE, "consumer@example.com")).thenReturn(Optional.empty());
        when(users.findByEmail(AccountKind.PATIENT, "consumer@example.com")).thenReturn(Optional.of(account));
        assertThat(service.resolve("consumer@example.com").user()).isSameAs(account);
    }

    @Test
    void portalDoesNotFindAPatientOnlyAccount() {
        when(channels.currentChannel()).thenReturn(SignInChannelPolicy.Channel.WEB_PORTAL);
        when(users.findByEmail(AccountKind.WORKFORCE, "consumer@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resolve("consumer@example.com"))
                .isInstanceOf(com.tattvamedha.moms.auth.exception.AuthenticationFailedException.class);
    }
}
