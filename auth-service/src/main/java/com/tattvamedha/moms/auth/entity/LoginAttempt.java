package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent LoginAttempt record owned by the Auth Service. */
@Entity
@Table(name = "auth_login_attempts", indexes={@Index(name="idx_login_user_time", columnList="user_account_id,attempted_at"), @Index(name="idx_login_ip_time", columnList="ip_address,attempted_at")})
public class LoginAttempt extends BaseEntity {

    @Column(name="user_account_id")
    private UUID userAccountId;

    @Column(name="login_identifier", length=200)
    private String loginIdentifier;

    @Enumerated(EnumType.STRING)
    @Column(name="login_method", nullable=false, length=20)
    private LoginMethod loginMethod;

    @Column(nullable=false)
    private boolean successful = false;

    @Enumerated(EnumType.STRING)
    @Column(name="failure_reason", length=40)
    private LoginFailureReason failureReason;

    @Column(name="ip_address", length=64)
    private String ipAddress;

    @Column(name="device_hash", length=128)
    private String deviceHash;

    @Column(name="attempted_at", nullable=false)
    private Instant attemptedAt = Instant.now();

    @Column(name="correlation_id", length=100)
    private String correlationId;

    public LoginAttempt() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public String getLoginIdentifier() { return loginIdentifier; }
    public void setLoginIdentifier(String loginIdentifier) { this.loginIdentifier = loginIdentifier; }
    public LoginMethod getLoginMethod() { return loginMethod; }
    public void setLoginMethod(LoginMethod loginMethod) { this.loginMethod = loginMethod; }
    public boolean isSuccessful() { return successful; }
    public void setSuccessful(boolean successful) { this.successful = successful; }
    public LoginFailureReason getFailureReason() { return failureReason; }
    public void setFailureReason(LoginFailureReason failureReason) { this.failureReason = failureReason; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
    public Instant getAttemptedAt() { return attemptedAt; }
    public void setAttemptedAt(Instant attemptedAt) { this.attemptedAt = attemptedAt; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }


}
