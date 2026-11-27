package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_contact_verification_history", indexes =
        @Index(name = "idx_contact_history_user_time", columnList = "user_account_id,verified_at"))
public class ContactVerificationHistory extends BaseEntity {
    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryChannel channel;
    @Column(name = "masked_contact", nullable = false, length = 200)
    private String maskedContact;
    @Column(name = "verification_purpose", nullable = false, length = 60)
    private String verificationPurpose;
    @Column(name = "verification_method", nullable = false, length = 60)
    private String verificationMethod;
    @Column(name = "verified_at", nullable = false)
    private Instant verifiedAt;
    @Column(name = "performed_by_user_id")
    private UUID performedByUserId;
    @Column(name = "admin_assisted", nullable = false)
    private boolean adminAssisted;
    @Column(name = "hospital_id")
    private UUID hospitalId;
    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID v) { userAccountId = v; }
    public DeliveryChannel getChannel() { return channel; }
    public void setChannel(DeliveryChannel v) { channel = v; }
    public String getMaskedContact() { return maskedContact; }
    public void setMaskedContact(String v) { maskedContact = v; }
    public String getVerificationPurpose() { return verificationPurpose; }
    public void setVerificationPurpose(String v) { verificationPurpose = v; }
    public String getVerificationMethod() { return verificationMethod; }
    public void setVerificationMethod(String v) { verificationMethod = v; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant v) { verifiedAt = v; }
    public UUID getPerformedByUserId() { return performedByUserId; }
    public void setPerformedByUserId(UUID v) { performedByUserId = v; }
    public boolean isAdminAssisted() { return adminAssisted; }
    public void setAdminAssisted(boolean v) { adminAssisted = v; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID v) { hospitalId = v; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String v) { correlationId = v; }
}
