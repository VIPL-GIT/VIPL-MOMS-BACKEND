package com.tattvamedha.moms.common.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JwtSecretGuardTest {

    private static MockEnvironment env(String secret, String environment) {
        MockEnvironment env = new MockEnvironment();
        if (secret != null) {
            env.setProperty("moms.security.jwt-secret", secret);
        }
        if (environment != null) {
            env.setProperty("MOMS_ENVIRONMENT", environment);
        }
        return env;
    }

    @Test
    void developmentSecretIsRejectedInProduction() {
        assertThatThrownBy(() -> JwtSecretGuard.verify(env(JwtSecretGuard.DEV_DEFAULT, "production")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("development JWT secret");
        assertThatThrownBy(() -> JwtSecretGuard.verify(env(JwtSecretGuard.DEV_DEFAULT, "staging")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void developmentSecretIsToleratedLocally() {
        assertThatCode(() -> JwtSecretGuard.verify(env(JwtSecretGuard.DEV_DEFAULT, null))).doesNotThrowAnyException();
        assertThatCode(() -> JwtSecretGuard.verify(env(JwtSecretGuard.DEV_DEFAULT, "test"))).doesNotThrowAnyException();
    }

    @Test
    void shortOrMissingSecretIsAlwaysRejected() {
        assertThatThrownBy(() -> JwtSecretGuard.verify(env("too-short", "local"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> JwtSecretGuard.verify(env(null, "local"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void strongSecretIsAcceptedInProduction() {
        assertThatCode(() -> JwtSecretGuard.verify(env("k8Qe0v3m2Xr7sTqL1pZy9WcBnH4dJfGa6uYiOeRt", "production"))).doesNotThrowAnyException();
    }
}
