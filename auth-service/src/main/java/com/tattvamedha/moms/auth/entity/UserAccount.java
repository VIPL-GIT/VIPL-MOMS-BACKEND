package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Persistent authentication identity owned by the Auth Service. */
@Entity
@Table(name = "auth_user_accounts", indexes = {
        @Index(name = "idx_user_mobile", columnList = "normalized_mobile"),
        @Index(name = "idx_user_email", columnList = "normalized_email"),
        @Index(name = "idx_user_org_hospital", columnList = "organization_id,primary_hospital_id")
})
public class UserAccount extends BaseEntity {
    @Column(name = "person_id")
    private UUID personId;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @Column(name = "normalized_username", nullable = false, unique = true, length = 100)
    private String normalizedUsername;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(length = 200)
    private String email;

    @Column(name = "normalized_email", unique = true, length = 200)
    private String normalizedEmail;

    @Column(name = "mobile_number", unique = true, length = 30)
    private String mobileNumber;

    @Column(name = "normalized_mobile", unique = true, length = 30)
    private String normalizedMobile;

    @Enumerated(EnumType.STRING)
    @Column(name = "user_type", nullable = false, length = 40)
    private UserType userType;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false, length = 40)
    private AccountStatus accountStatus = AccountStatus.PENDING_ACTIVATION;

    @Column(name = "organization_id")
    private UUID organizationId;

    @Column(name = "primary_hospital_id")
    private UUID primaryHospitalId;

    @Column(name = "staff_id", unique = true)
    private UUID staffId;

    @Column(name = "primary_department_id")
    private UUID primaryDepartmentId;

    @Column(name = "web_access_enabled", nullable = false)
    private boolean webAccessEnabled = true;

    @Column(name = "mobile_access_enabled", nullable = false)
    private boolean mobileAccessEnabled = true;

    @Column(name = "administration_managed", nullable = false)
    private boolean administrationManaged;

    @Column(name = "otp_login_enabled", nullable = false)
    private boolean otpLoginEnabled = true;

    @Column(name = "password_login_enabled", nullable = false)
    private boolean passwordLoginEnabled;

    @Column(name = "first_login_setup_required", nullable = false)
    private boolean firstLoginSetupRequired = true;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified;

    @Column(name = "prime_super_admin", nullable = false)
    private boolean primeSuperAdmin;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "mobile_verified_at")
    private Instant mobileVerifiedAt;

    @Column(name = "profile_image_url", length = 1000)
    private String profileImageUrl;

    @Column(name = "profile_image_storage_key", length = 500)
    private String profileImageStorageKey;

    @Column(name = "profile_image_content_type", length = 100)
    private String profileImageContentType;

    @Column(name = "profile_image_updated_at")
    private Instant profileImageUpdatedAt;

    @Column(name = "registered_at")
    private Instant registeredAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "last_failed_login_at")
    private Instant lastFailedLoginAt;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    public UUID getPersonId() { return personId; }
    public void setPersonId(UUID personId) { this.personId = personId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getNormalizedUsername() { return normalizedUsername; }
    public void setNormalizedUsername(String normalizedUsername) { this.normalizedUsername = normalizedUsername; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getNormalizedEmail() { return normalizedEmail; }
    public void setNormalizedEmail(String normalizedEmail) { this.normalizedEmail = normalizedEmail; }
    public String getMobileNumber() { return mobileNumber; }
    public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
    public String getNormalizedMobile() { return normalizedMobile; }
    public void setNormalizedMobile(String normalizedMobile) { this.normalizedMobile = normalizedMobile; }
    public UserType getUserType() { return userType; }
    public void setUserType(UserType userType) { this.userType = userType; }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus; }
    public UUID getOrganizationId() { return organizationId; }
    public void setOrganizationId(UUID organizationId) { this.organizationId = organizationId; }
    public UUID getPrimaryHospitalId() { return primaryHospitalId; }
    public void setPrimaryHospitalId(UUID primaryHospitalId) { this.primaryHospitalId = primaryHospitalId; }
    public UUID getStaffId() { return staffId; }
    public void setStaffId(UUID staffId) { this.staffId = staffId; }
    public UUID getPrimaryDepartmentId() { return primaryDepartmentId; }
    public void setPrimaryDepartmentId(UUID primaryDepartmentId) { this.primaryDepartmentId = primaryDepartmentId; }
    public boolean isWebAccessEnabled() { return webAccessEnabled; }
    public void setWebAccessEnabled(boolean webAccessEnabled) { this.webAccessEnabled = webAccessEnabled; }
    public boolean isMobileAccessEnabled() { return mobileAccessEnabled; }
    public void setMobileAccessEnabled(boolean mobileAccessEnabled) { this.mobileAccessEnabled = mobileAccessEnabled; }
    public boolean isAdministrationManaged() { return administrationManaged; }
    public void setAdministrationManaged(boolean administrationManaged) { this.administrationManaged = administrationManaged; }
    public boolean isOtpLoginEnabled() { return otpLoginEnabled; }
    public void setOtpLoginEnabled(boolean otpLoginEnabled) { this.otpLoginEnabled = otpLoginEnabled; }
    public boolean isPasswordLoginEnabled() { return passwordLoginEnabled; }
    public void setPasswordLoginEnabled(boolean passwordLoginEnabled) { this.passwordLoginEnabled = passwordLoginEnabled; }
    public boolean isFirstLoginSetupRequired() { return firstLoginSetupRequired; }
    public void setFirstLoginSetupRequired(boolean firstLoginSetupRequired) { this.firstLoginSetupRequired = firstLoginSetupRequired; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public boolean isMobileVerified() { return mobileVerified; }
    public void setMobileVerified(boolean mobileVerified) { this.mobileVerified = mobileVerified; }
    public boolean isPrimeSuperAdmin() { return primeSuperAdmin; }
    public void setPrimeSuperAdmin(boolean primeSuperAdmin) { this.primeSuperAdmin = primeSuperAdmin; }
    public Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public void setEmailVerifiedAt(Instant emailVerifiedAt) { this.emailVerifiedAt = emailVerifiedAt; }
    public Instant getMobileVerifiedAt() { return mobileVerifiedAt; }
    public void setMobileVerifiedAt(Instant mobileVerifiedAt) { this.mobileVerifiedAt = mobileVerifiedAt; }

    public String getProfileImageUrl() { return profileImageUrl; }
    public void setProfileImageUrl(String profileImageUrl) { this.profileImageUrl = profileImageUrl; }
    public String getProfileImageStorageKey() { return profileImageStorageKey; }
    public void setProfileImageStorageKey(String profileImageStorageKey) { this.profileImageStorageKey = profileImageStorageKey; }
    public String getProfileImageContentType() { return profileImageContentType; }
    public void setProfileImageContentType(String profileImageContentType) { this.profileImageContentType = profileImageContentType; }
    public Instant getProfileImageUpdatedAt() { return profileImageUpdatedAt; }
    public void setProfileImageUpdatedAt(Instant profileImageUpdatedAt) { this.profileImageUpdatedAt = profileImageUpdatedAt; }
    public Instant getRegisteredAt() { return registeredAt; }
    public void setRegisteredAt(Instant registeredAt) { this.registeredAt = registeredAt; }
    public Instant getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(Instant lastLoginAt) { this.lastLoginAt = lastLoginAt; }
    public Instant getLastFailedLoginAt() { return lastFailedLoginAt; }
    public void setLastFailedLoginAt(Instant lastFailedLoginAt) { this.lastFailedLoginAt = lastFailedLoginAt; }
    public int getFailedLoginCount() { return failedLoginCount; }
    public void setFailedLoginCount(int failedLoginCount) { this.failedLoginCount = failedLoginCount; }
    public Instant getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(Instant lockedUntil) { this.lockedUntil = lockedUntil; }

    public boolean isConsumer() { return userType == UserType.HEALTHCARE_USER_CONSUMER; }
    public boolean isActive() {
        return accountStatus == AccountStatus.ACTIVE
                && (lockedUntil == null || lockedUntil.isBefore(Instant.now()));
    }
    public boolean canVerifyFirstLoginOtp() {
        return accountStatus == AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                || accountStatus == AccountStatus.PENDING_ACTIVATION;
    }
    public void recordSuccessfulLogin() {
        lastLoginAt = Instant.now();
        failedLoginCount = 0;
        lastFailedLoginAt = null;
        lockedUntil = null;
    }
    public void recordFailedLogin(int maximumAttempts, long lockMinutes) {
        failedLoginCount++;
        lastFailedLoginAt = Instant.now();
        if (failedLoginCount >= maximumAttempts) {
            accountStatus = AccountStatus.LOCKED;
            lockedUntil = Instant.now().plusSeconds(lockMinutes * 60);
        }
    }
}
