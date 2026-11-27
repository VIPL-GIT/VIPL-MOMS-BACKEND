package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent OtpChallenge record owned by the Auth Service. */
@Entity
@Table(name = "auth_otp_challenges", indexes=@Index(name="idx_otp_user_status", columnList="user_account_id,status"))
public class OtpChallenge extends BaseEntity {

    @Column(name="user_account_id", nullable=false)
    private UUID userAccountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private DeliveryChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private OtpPurpose purpose = OtpPurpose.LOGIN;

    @Column(name="destination_masked", nullable=false, length=200)
    private String destinationMasked;

    @Column(name="destination_hash", length=128)
    private String destinationHash;

    @Column(name="code_hash", nullable=false, length=128)
    private String codeHash;

    @Column(name="issued_at", nullable=false)
    private Instant issuedAt = Instant.now();

    @Column(name="expires_at", nullable=false)
    private Instant expiresAt;

    @Column(name="verified_at")
    private Instant verifiedAt;

    @Column(name="attempt_count", nullable=false)
    private int attemptCount = 0;

    @Column(name="maximum_attempts", nullable=false)
    private int maximumAttempts = 5;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private ChallengeStatus status = ChallengeStatus.PENDING;

    @Column(name="request_ip", length=64)
    private String requestIp;

    @Column(name="device_hash", length=128)
    private String deviceHash;

    public OtpChallenge() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public DeliveryChannel getChannel() { return channel; }
    public void setChannel(DeliveryChannel channel) { this.channel = channel; }
    public OtpPurpose getPurpose() { return purpose; }
    public void setPurpose(OtpPurpose purpose) { this.purpose = purpose; }
    public String getDestinationMasked() { return destinationMasked; }
    public void setDestinationMasked(String destinationMasked) { this.destinationMasked = destinationMasked; }
    public String getDestinationHash() { return destinationHash; }
    public void setDestinationHash(String destinationHash) { this.destinationHash = destinationHash; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
    public int getMaximumAttempts() { return maximumAttempts; }
    public void setMaximumAttempts(int maximumAttempts) { this.maximumAttempts = maximumAttempts; }
    public ChallengeStatus getStatus() { return status; }
    public void setStatus(ChallengeStatus status) { this.status = status; }
    public String getRequestIp() { return requestIp; }
    public void setRequestIp(String requestIp) { this.requestIp = requestIp; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }


    public boolean isExpired(Instant now) { return expiresAt == null || !expiresAt.isAfter(now); }
    public void incrementAttempt() { attemptCount++; }

}
