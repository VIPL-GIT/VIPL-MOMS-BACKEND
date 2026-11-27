package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.ActionTokenPurpose;
import com.tattvamedha.moms.auth.entity.enums.ActionTokenStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One-time hashed token for first-login setup or password reset. */
@Entity
@Table(name = "auth_account_action_tokens", indexes = {
        @Index(name = "idx_action_token_hash", columnList = "token_hash"),
        @Index(name = "idx_action_token_user_purpose", columnList = "user_account_id,purpose,status")
})
public class AccountActionToken extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ActionTokenPurpose purpose;
    @Column(name = "token_hash", nullable = false, unique = true, length = 128)
    private String tokenHash;
    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "consumed_at")
    private Instant consumedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActionTokenStatus status = ActionTokenStatus.ACTIVE;
    @Column(name = "request_ip", length = 64)
    private String requestIp;
    @Column(name = "device_hash", length = 128)
    private String deviceHash;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public ActionTokenPurpose getPurpose() { return purpose; }
    public void setPurpose(ActionTokenPurpose purpose) { this.purpose = purpose; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getConsumedAt() { return consumedAt; }
    public void setConsumedAt(Instant consumedAt) { this.consumedAt = consumedAt; }
    public ActionTokenStatus getStatus() { return status; }
    public void setStatus(ActionTokenStatus status) { this.status = status; }
    public String getRequestIp() { return requestIp; }
    public void setRequestIp(String requestIp) { this.requestIp = requestIp; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
}
