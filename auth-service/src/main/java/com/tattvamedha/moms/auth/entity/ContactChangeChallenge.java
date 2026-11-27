package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.ContactChangeMode;
import com.tattvamedha.moms.auth.entity.enums.ContactChangeStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Auditable two-stage old-contact/new-contact change challenge. */
@Entity
@Table(name = "auth_contact_change_challenges", indexes = {
        @Index(name = "idx_contact_change_user_status", columnList = "user_account_id,status"),
        @Index(name = "idx_contact_change_actor", columnList = "initiated_by_user_id,created_at")
})
public class ContactChangeChallenge extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Column(name = "initiated_by_user_id", nullable = false)
    private UUID initiatedByUserId;
    @Column(name = "hospital_id")
    private UUID hospitalId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ContactChangeMode mode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryChannel channel;
    @Column(name = "old_contact_masked", length = 200)
    private String oldContactMasked;
    @Column(name = "old_contact_hash", length = 128)
    private String oldContactHash;
    @Enumerated(EnumType.STRING)
    @Column(name = "old_verification_channel", length = 20)
    private DeliveryChannel oldVerificationChannel;
    @Column(name = "old_otp_hash", length = 128)
    private String oldOtpHash;
    @Column(name = "old_verified_at")
    private Instant oldVerifiedAt;
    @Column(name = "new_contact_value", nullable = false, length = 320)
    private String newContactValue;
    @Column(name = "normalized_new_contact", nullable = false, length = 320)
    private String normalizedNewContact;
    @Column(name = "new_contact_masked", nullable = false, length = 200)
    private String newContactMasked;
    @Column(name = "new_otp_hash", length = 128)
    private String newOtpHash;
    @Column(name = "new_verified_at")
    private Instant newVerifiedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ContactChangeStatus status;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
    @Column(name = "maximum_attempts", nullable = false)
    private int maximumAttempts;
    @Column(name = "device_hash", length = 128)
    private String deviceHash;
    @Column(name = "request_ip", length = 64)
    private String requestIp;
    @Column(length = 1000)
    private String reason;
    @Column(name = "reference_number", length = 150)
    private String referenceNumber;
    @Column(name = "completed_at")
    private Instant completedAt;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID value) { this.userAccountId = value; }
    public UUID getInitiatedByUserId() { return initiatedByUserId; }
    public void setInitiatedByUserId(UUID value) { this.initiatedByUserId = value; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID value) { this.hospitalId = value; }
    public ContactChangeMode getMode() { return mode; }
    public void setMode(ContactChangeMode value) { this.mode = value; }
    public DeliveryChannel getChannel() { return channel; }
    public void setChannel(DeliveryChannel value) { this.channel = value; }
    public String getOldContactMasked() { return oldContactMasked; }
    public void setOldContactMasked(String value) { this.oldContactMasked = value; }
    public String getOldContactHash() { return oldContactHash; }
    public void setOldContactHash(String value) { this.oldContactHash = value; }
    public DeliveryChannel getOldVerificationChannel() { return oldVerificationChannel; }
    public void setOldVerificationChannel(DeliveryChannel value) { this.oldVerificationChannel = value; }
    public String getOldOtpHash() { return oldOtpHash; }
    public void setOldOtpHash(String value) { this.oldOtpHash = value; }
    public Instant getOldVerifiedAt() { return oldVerifiedAt; }
    public void setOldVerifiedAt(Instant value) { this.oldVerifiedAt = value; }
    public String getNewContactValue() { return newContactValue; }
    public void setNewContactValue(String value) { this.newContactValue = value; }
    public String getNormalizedNewContact() { return normalizedNewContact; }
    public void setNormalizedNewContact(String value) { this.normalizedNewContact = value; }
    public String getNewContactMasked() { return newContactMasked; }
    public void setNewContactMasked(String value) { this.newContactMasked = value; }
    public String getNewOtpHash() { return newOtpHash; }
    public void setNewOtpHash(String value) { this.newOtpHash = value; }
    public Instant getNewVerifiedAt() { return newVerifiedAt; }
    public void setNewVerifiedAt(Instant value) { this.newVerifiedAt = value; }
    public ContactChangeStatus getStatus() { return status; }
    public void setStatus(ContactChangeStatus value) { this.status = value; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant value) { this.expiresAt = value; }
    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int value) { this.attemptCount = value; }
    public int getMaximumAttempts() { return maximumAttempts; }
    public void setMaximumAttempts(int value) { this.maximumAttempts = value; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String value) { this.deviceHash = value; }
    public String getRequestIp() { return requestIp; }
    public void setRequestIp(String value) { this.requestIp = value; }
    public String getReason() { return reason; }
    public void setReason(String value) { this.reason = value; }
    public String getReferenceNumber() { return referenceNumber; }
    public void setReferenceNumber(String value) { this.referenceNumber = value; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant value) { this.completedAt = value; }
    public void incrementAttempt() { attemptCount++; }
    public boolean expired(Instant now) { return expiresAt == null || !expiresAt.isAfter(now); }
}
