package com.tattvamedha.moms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Historical password hashes used only to prevent password reuse. */
@Entity
@Table(name = "auth_password_history", indexes =
        @Index(name = "idx_password_history_user_time", columnList = "user_account_id,changed_at"))
public class PasswordHistory extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Column(name = "password_hash", nullable = false, length = 200)
    private String passwordHash;
    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public Instant getChangedAt() { return changedAt; }
    public void setChangedAt(Instant changedAt) { this.changedAt = changedAt; }
}
