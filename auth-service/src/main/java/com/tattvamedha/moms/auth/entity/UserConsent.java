package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.ConsentStatus;
import com.tattvamedha.moms.auth.entity.enums.ConsentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Versioned consent record for registration and biometric authentication. */
@Entity
@Table(name = "auth_user_consents", indexes =
        @Index(name = "idx_user_consent_type", columnList = "user_account_id,consent_type,status"))
public class UserConsent extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, length = 40)
    private ConsentType consentType;
    @Column(name = "consent_version", nullable = false, length = 50)
    private String consentVersion;
    @Column(name = "consent_text_hash", nullable = false, length = 128)
    private String consentTextHash;
    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;
    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConsentStatus status = ConsentStatus.GRANTED;
    @Column(name = "ip_address", length = 64)
    private String ipAddress;
    @Column(name = "device_hash", length = 128)
    private String deviceHash;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public ConsentType getConsentType() { return consentType; }
    public void setConsentType(ConsentType consentType) { this.consentType = consentType; }
    public String getConsentVersion() { return consentVersion; }
    public void setConsentVersion(String consentVersion) { this.consentVersion = consentVersion; }
    public String getConsentTextHash() { return consentTextHash; }
    public void setConsentTextHash(String consentTextHash) { this.consentTextHash = consentTextHash; }
    public Instant getGrantedAt() { return grantedAt; }
    public void setGrantedAt(Instant grantedAt) { this.grantedAt = grantedAt; }
    public Instant getWithdrawnAt() { return withdrawnAt; }
    public void setWithdrawnAt(Instant withdrawnAt) { this.withdrawnAt = withdrawnAt; }
    public ConsentStatus getStatus() { return status; }
    public void setStatus(ConsentStatus status) { this.status = status; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
}
