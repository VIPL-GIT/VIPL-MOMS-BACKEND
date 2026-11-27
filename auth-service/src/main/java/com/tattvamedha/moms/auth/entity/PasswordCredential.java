package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.CredentialStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

/** Current password credential. Raw passwords are never stored. */
@Entity
@Table(name = "auth_password_credentials", uniqueConstraints =
        @UniqueConstraint(name = "uk_password_credential_user", columnNames = "user_account_id"))
public class PasswordCredential extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Column(name = "password_hash", nullable = false, length = 200)
    private String passwordHash;
    @Column(name = "algorithm", nullable = false, length = 40)
    private String algorithm = "BCRYPT";
    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;
    @Column(name = "expires_at")
    private Instant expiresAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CredentialStatus status = CredentialStatus.ACTIVE;
    /** Set when an administrator assigned the password: the user must choose a new one at next sign-in. */
    @Column(name = "change_required", nullable = false)
    private boolean changeRequired;

    public boolean isChangeRequired() { return changeRequired; }
    public void setChangeRequired(boolean changeRequired) { this.changeRequired = changeRequired; }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getAlgorithm() { return algorithm; }
    public void setAlgorithm(String algorithm) { this.algorithm = algorithm; }
    public Instant getPasswordChangedAt() { return passwordChangedAt; }
    public void setPasswordChangedAt(Instant passwordChangedAt) { this.passwordChangedAt = passwordChangedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public CredentialStatus getStatus() { return status; }
    public void setStatus(CredentialStatus status) { this.status = status; }
}
