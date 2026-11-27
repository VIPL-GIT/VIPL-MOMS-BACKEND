package com.tattvamedha.moms.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.entity.PasswordCredential;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.repository.PasswordCredentialRepository;
import com.tattvamedha.moms.auth.repository.PasswordHistoryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordExpiryPolicyTest {
    @Test
    void calculatesExpiryFromCurrentYamlPolicy() {
        PasswordCredentialRepository credentials = mock(PasswordCredentialRepository.class);
        PasswordHistoryRepository history = mock(PasswordHistoryRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuthSecurityProperties properties = new AuthSecurityProperties();
        properties.setPasswordExpiryDays(60);
        PasswordServiceImpl service = new PasswordServiceImpl(
                credentials, history, encoder, properties);

        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        PasswordCredential credential = new PasswordCredential();
        Instant changedAt = Instant.now().minus(61, ChronoUnit.DAYS);
        credential.setPasswordChangedAt(changedAt);
        when(credentials.findByUserAccountId(user.getId()))
                .thenReturn(Optional.of(credential));

        assertThat(service.passwordExpiresAt(user))
                .isEqualTo(changedAt.plus(60, ChronoUnit.DAYS));
        assertThat(service.isPasswordChangeRequired(user)).isTrue();
    }

    @Test
    void zeroDaysDisablesPasswordExpiry() {
        PasswordCredentialRepository credentials = mock(PasswordCredentialRepository.class);
        PasswordHistoryRepository history = mock(PasswordHistoryRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuthSecurityProperties properties = new AuthSecurityProperties();
        properties.setPasswordExpiryDays(0);
        PasswordServiceImpl service = new PasswordServiceImpl(
                credentials, history, encoder, properties);

        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());

        assertThat(service.passwordExpiresAt(user)).isNull();
        assertThat(service.isPasswordChangeRequired(user)).isFalse();
    }
}
