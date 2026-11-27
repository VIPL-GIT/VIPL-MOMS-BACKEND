package com.tattvamedha.moms.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Environment-backed bootstrap values for the one global prime super administrator.
 * Values are used only when the database does not already contain a prime administrator.
 * The legacy password property is retained for configuration compatibility but
 * is not persisted or enabled. The permanent password is created during the
 * OTP-verified first-login password setup.
 */
@ConfigurationProperties(prefix = "moms.bootstrap.prime-super-admin")
public class PrimeSuperAdminProperties {
    private boolean enabled = true;
    private String username;
    private String displayName;
    private String email;
    private String mobile;
    /** @deprecated Permanent credentials are created during first-login setup. */
    @Deprecated
    private String password;
    private String personId;
    private String organizationId;
    private String primaryHospitalId;
    private boolean emailVerified = true;
    private boolean mobileVerified = true;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getMobile() { return mobile; }
    public void setMobile(String mobile) { this.mobile = mobile; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getPersonId() { return personId; }
    public void setPersonId(String personId) { this.personId = personId; }
    public String getOrganizationId() { return organizationId; }
    public void setOrganizationId(String organizationId) { this.organizationId = organizationId; }
    public String getPrimaryHospitalId() { return primaryHospitalId; }
    public void setPrimaryHospitalId(String primaryHospitalId) { this.primaryHospitalId = primaryHospitalId; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public boolean isMobileVerified() { return mobileVerified; }
    public void setMobileVerified(boolean mobileVerified) { this.mobileVerified = mobileVerified; }
}
