package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.UserAccount;
import java.time.Instant;
import java.util.UUID;

public interface PasswordService {
    void validateCandidate(UserAccount user, String password);
    void setInitialPassword(UserAccount user, String password, UUID actorId);
    void resetPassword(UserAccount user, String password, UUID actorId);
    boolean matches(UserAccount user, String rawPassword);

    /** Returns true when the user already has a persisted password credential. */
    boolean isConfigured(UserAccount user);

    /** Returns the effective expiry instant, or null when expiry is disabled. */
    Instant passwordExpiresAt(UserAccount user);

    /** Returns true once the configured password lifetime has elapsed. */
    boolean isPasswordChangeRequired(UserAccount user);

    /**
     * Administrator assigns a password (creates the credential when missing). When
     * {@code requireChange} is true the user must choose a new password at next sign-in.
     */
    void adminSetPassword(UserAccount user, String password, UUID actorId, boolean requireChange);

    /** Revokes the current credential so password sign-in stops working until a new one is set. */
    void revokeCredential(UserAccount user, UUID actorId);

    /** True when an administrator-assigned password has not been replaced by the user yet. */
    boolean isChangeForced(UserAccount user);
}
