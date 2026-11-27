package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.ConsumerRegistrationStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.Gender;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** OTP-backed self-registration challenge for healthcare-user consumers only. */
@Entity
@Table(name = "auth_consumer_registrations", indexes = {
        @Index(name = "idx_consumer_registration_identifier", columnList = "normalized_identifier,status")
})
public class HealthcareConsumerRegistration extends BaseEntity {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryChannel channel;
    @Column(nullable = false, length = 200)
    private String identifier;
    @Column(name = "normalized_identifier", nullable = false, length = 200)
    private String normalizedIdentifier;
    @Column(name = "destination_masked", nullable = false, length = 200)
    private String destinationMasked;
    @Column(name = "otp_hash", nullable = false, length = 128)
    private String otpHash;
    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "verified_at")
    private Instant verifiedAt;
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
    @Column(name = "maximum_attempts", nullable = false)
    private int maximumAttempts;
    @Column(name = "registration_token_hash", length = 128)
    private String registrationTokenHash;
    @Column(name = "registration_token_expires_at")
    private Instant registrationTokenExpiresAt;
    @Column(name = "completed_at")
    private Instant completedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ConsumerRegistrationStatus status = ConsumerRegistrationStatus.OTP_PENDING;
    @Column(name = "first_name", length = 100)
    private String firstName;
    @Column(name = "middle_name", length = 100)
    private String middleName;
    @Column(name = "last_name", length = 100)
    private String lastName;
    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Gender gender;
    @Column(name = "preferred_language", length = 20)
    private String preferredLanguage;
    @Column(length = 60)
    private String timezone;
    @Column(name = "resulting_user_account_id")
    private UUID resultingUserAccountId;
    @Column(name = "request_ip", length = 64)
    private String requestIp;
    @Column(name = "device_hash", length = 128)
    private String deviceHash;

    public DeliveryChannel getChannel() { return channel; }
    public void setChannel(DeliveryChannel channel) { this.channel = channel; }
    public String getIdentifier() { return identifier; }
    public void setIdentifier(String identifier) { this.identifier = identifier; }
    public String getNormalizedIdentifier() { return normalizedIdentifier; }
    public void setNormalizedIdentifier(String normalizedIdentifier) { this.normalizedIdentifier = normalizedIdentifier; }
    public String getDestinationMasked() { return destinationMasked; }
    public void setDestinationMasked(String destinationMasked) { this.destinationMasked = destinationMasked; }
    public String getOtpHash() { return otpHash; }
    public void setOtpHash(String otpHash) { this.otpHash = otpHash; }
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
    public String getRegistrationTokenHash() { return registrationTokenHash; }
    public void setRegistrationTokenHash(String registrationTokenHash) { this.registrationTokenHash = registrationTokenHash; }
    public Instant getRegistrationTokenExpiresAt() { return registrationTokenExpiresAt; }
    public void setRegistrationTokenExpiresAt(Instant registrationTokenExpiresAt) { this.registrationTokenExpiresAt = registrationTokenExpiresAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public ConsumerRegistrationStatus getStatus() { return status; }
    public void setStatus(ConsumerRegistrationStatus status) { this.status = status; }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getMiddleName() { return middleName; }
    public void setMiddleName(String middleName) { this.middleName = middleName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public Gender getGender() { return gender; }
    public void setGender(Gender gender) { this.gender = gender; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public UUID getResultingUserAccountId() { return resultingUserAccountId; }
    public void setResultingUserAccountId(UUID resultingUserAccountId) { this.resultingUserAccountId = resultingUserAccountId; }
    public String getRequestIp() { return requestIp; }
    public void setRequestIp(String requestIp) { this.requestIp = requestIp; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
}
