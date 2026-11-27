package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent RefreshToken record owned by the Auth Service. */
@Entity
@Table(name = "auth_refresh_tokens", indexes={@Index(name="idx_refresh_session", columnList="session_id"), @Index(name="idx_refresh_family", columnList="token_family_id")})
public class RefreshToken extends BaseEntity {

    @Column(name="user_account_id", nullable=false)
    private UUID userAccountId;

    @Column(name="session_id", nullable=false)
    private UUID sessionId;

    @Column(name="token_hash", nullable=false, unique=true, length=128)
    private String tokenHash;

    @Column(name="token_family_id", nullable=false)
    private UUID tokenFamilyId;

    @Column(name="issued_at", nullable=false)
    private Instant issuedAt = Instant.now();

    @Column(name="expires_at", nullable=false)
    private Instant expiresAt;

    @Column(name="last_used_at")
    private Instant lastUsedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private RefreshTokenStatus status = RefreshTokenStatus.ACTIVE;

    @Column(name="rotated_to_id")
    private UUID rotatedToId;

    @Column(name="revoked_at")
    private Instant revokedAt;

    @Column(name="revoke_reason", length=500)
    private String revokeReason;

    public RefreshToken() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public UUID getSessionId() { return sessionId; }
    public void setSessionId(UUID sessionId) { this.sessionId = sessionId; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public UUID getTokenFamilyId() { return tokenFamilyId; }
    public void setTokenFamilyId(UUID tokenFamilyId) { this.tokenFamilyId = tokenFamilyId; }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
    public RefreshTokenStatus getStatus() { return status; }
    public void setStatus(RefreshTokenStatus status) { this.status = status; }
    public UUID getRotatedToId() { return rotatedToId; }
    public void setRotatedToId(UUID rotatedToId) { this.rotatedToId = rotatedToId; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }


    public boolean isExpired(Instant now) { return expiresAt == null || !expiresAt.isAfter(now); }

}
