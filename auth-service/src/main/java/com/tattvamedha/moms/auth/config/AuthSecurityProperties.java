package com.tattvamedha.moms.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Externalized authentication, password, OTP, token and session settings. */
@ConfigurationProperties(prefix = "moms.security")
public class AuthSecurityProperties {
    private String jwtSecret;
    private String hashPepper;
    private long accessTokenMinutes = 15;
    private long refreshTokenDays = 14;
    private int otpLength = 6;
    private long otpTtlSeconds = 300;
    private int otpMaximumAttempts = 5;
    private int otpMaximumRequestsPerWindow = 5;
    private long otpRequestWindowSeconds = 300;
    private int maximumLoginFailures = 5;
    private long accountLockMinutes = 30;
    private long registrationTokenMinutes = 10;
    private long firstLoginSetupTokenMinutes = 20;
    private long passwordResetTokenMinutes = 10;
    private int passwordMinimumLength = 12;
    private int passwordHistoryCount = 5;
    private int bcryptStrength = 12;
    private long passwordExpiryDays = 60;
    private boolean maintenanceEnforcementEnabled = true;
    private boolean passwordChangeMandatory = true;
    private boolean cleanupEnabled = true;
    private long cleanupFixedDelayMillis = 21600000;
    private long expiredTokenRetentionDays = 30;
    private long loginAttemptRetentionDays = 180;
    private long securityEventRetentionDays = 730;
    private boolean trustForwardedHeaders;
    private String deviceHeader = "X-Device-Identifier";
    private String deviceInstallationHeader = "X-Device-Installation-ID";
    private boolean replaceSameDeviceSession = true;
    private boolean otpDevLogCode;
    private int maximumActiveSessionsPerUser = 5;
    private int maximumPrimeAdminSessions = 2;
    private long recentAuthenticationMinutes = 10;
    private long sessionActivityUpdateSeconds = 60;

    public String getJwtSecret() { return jwtSecret; }
    public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
    public String getHashPepper() { return hashPepper; }
    public void setHashPepper(String hashPepper) { this.hashPepper = hashPepper; }
    public long getAccessTokenMinutes() { return accessTokenMinutes; }
    public void setAccessTokenMinutes(long value) { this.accessTokenMinutes = value; }
    public long getRefreshTokenDays() { return refreshTokenDays; }
    public void setRefreshTokenDays(long value) { this.refreshTokenDays = value; }
    public int getOtpLength() { return otpLength; }
    public void setOtpLength(int value) { this.otpLength = value; }
    public long getOtpTtlSeconds() { return otpTtlSeconds; }
    public void setOtpTtlSeconds(long value) { this.otpTtlSeconds = value; }
    public int getOtpMaximumAttempts() { return otpMaximumAttempts; }
    public void setOtpMaximumAttempts(int value) { this.otpMaximumAttempts = value; }
    public int getOtpMaximumRequestsPerWindow() { return otpMaximumRequestsPerWindow; }
    public void setOtpMaximumRequestsPerWindow(int value) { this.otpMaximumRequestsPerWindow = value; }
    public long getOtpRequestWindowSeconds() { return otpRequestWindowSeconds; }
    public void setOtpRequestWindowSeconds(long value) { this.otpRequestWindowSeconds = value; }
    public int getMaximumLoginFailures() { return maximumLoginFailures; }
    public void setMaximumLoginFailures(int value) { this.maximumLoginFailures = value; }
    public long getAccountLockMinutes() { return accountLockMinutes; }
    public void setAccountLockMinutes(long value) { this.accountLockMinutes = value; }
    public long getRegistrationTokenMinutes() { return registrationTokenMinutes; }
    public void setRegistrationTokenMinutes(long value) { this.registrationTokenMinutes = value; }
    public long getFirstLoginSetupTokenMinutes() { return firstLoginSetupTokenMinutes; }
    public void setFirstLoginSetupTokenMinutes(long value) { this.firstLoginSetupTokenMinutes = value; }
    public long getPasswordResetTokenMinutes() { return passwordResetTokenMinutes; }
    public void setPasswordResetTokenMinutes(long value) { this.passwordResetTokenMinutes = value; }
    public int getPasswordMinimumLength() { return passwordMinimumLength; }
    public void setPasswordMinimumLength(int value) { this.passwordMinimumLength = value; }
    public int getPasswordHistoryCount() { return passwordHistoryCount; }
    public void setPasswordHistoryCount(int value) { this.passwordHistoryCount = value; }
    public int getBcryptStrength() { return bcryptStrength; }
    public void setBcryptStrength(int value) { this.bcryptStrength = value; }
    public long getPasswordExpiryDays() { return passwordExpiryDays; }
    public void setPasswordExpiryDays(long value) { this.passwordExpiryDays = value; }
    public boolean isMaintenanceEnforcementEnabled() { return maintenanceEnforcementEnabled; }
    public void setMaintenanceEnforcementEnabled(boolean value) { this.maintenanceEnforcementEnabled = value; }
    public boolean isPasswordChangeMandatory() { return passwordChangeMandatory; }
    public void setPasswordChangeMandatory(boolean value) { this.passwordChangeMandatory = value; }
    public boolean isCleanupEnabled() { return cleanupEnabled; }
    public void setCleanupEnabled(boolean value) { this.cleanupEnabled = value; }
    public long getCleanupFixedDelayMillis() { return cleanupFixedDelayMillis; }
    public void setCleanupFixedDelayMillis(long value) { this.cleanupFixedDelayMillis = value; }
    public long getExpiredTokenRetentionDays() { return expiredTokenRetentionDays; }
    public void setExpiredTokenRetentionDays(long value) { this.expiredTokenRetentionDays = value; }
    public long getLoginAttemptRetentionDays() { return loginAttemptRetentionDays; }
    public void setLoginAttemptRetentionDays(long value) { this.loginAttemptRetentionDays = value; }
    public long getSecurityEventRetentionDays() { return securityEventRetentionDays; }
    public void setSecurityEventRetentionDays(long value) { this.securityEventRetentionDays = value; }
    public boolean isTrustForwardedHeaders() { return trustForwardedHeaders; }
    public void setTrustForwardedHeaders(boolean value) { this.trustForwardedHeaders = value; }
    public String getDeviceHeader() { return deviceHeader; }
    public void setDeviceHeader(String value) { this.deviceHeader = value; }
    public String getDeviceInstallationHeader() { return deviceInstallationHeader; }
    public void setDeviceInstallationHeader(String value) { this.deviceInstallationHeader = value; }
    public boolean isReplaceSameDeviceSession() { return replaceSameDeviceSession; }
    public void setReplaceSameDeviceSession(boolean value) { this.replaceSameDeviceSession = value; }
    public boolean isOtpDevLogCode() { return otpDevLogCode; }
    public void setOtpDevLogCode(boolean value) { this.otpDevLogCode = value; }
    public int getMaximumActiveSessionsPerUser() { return maximumActiveSessionsPerUser; }
    public void setMaximumActiveSessionsPerUser(int value) { this.maximumActiveSessionsPerUser = value; }
    public int getMaximumPrimeAdminSessions() { return maximumPrimeAdminSessions; }
    public void setMaximumPrimeAdminSessions(int value) { this.maximumPrimeAdminSessions = value; }
    public long getRecentAuthenticationMinutes() { return recentAuthenticationMinutes; }
    public void setRecentAuthenticationMinutes(long value) { this.recentAuthenticationMinutes = value; }
    public long getSessionActivityUpdateSeconds() { return sessionActivityUpdateSeconds; }
    public void setSessionActivityUpdateSeconds(long value) { this.sessionActivityUpdateSeconds = value; }
}
