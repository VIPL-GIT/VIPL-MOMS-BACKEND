package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.config.PrimeSuperAdminProperties;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarantees that exactly one global Prime Super Administrator exists.
 *
 * <p>A newly bootstrapped Prime Super Administrator is intentionally created
 * without a password. The account must verify an OTP and then choose its password
 * (first-login setup) before it receives an authenticated session. An existing
 * Prime Super Administrator is never modified at startup.</p>
 */
@Service
public class PrimeSuperAdminProvisioningService {
    private static final Logger log = LoggerFactory.getLogger(PrimeSuperAdminProvisioningService.class);
    private static final String PLATFORM_ADMIN_ROLE = "PLATFORM_ADMIN";

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final UserRoleAssignmentRepository assignments;
    private final PrimeSuperAdminProperties properties;

    public PrimeSuperAdminProvisioningService(
            UserAccountRepository users,
            RoleRepository roles,
            UserRoleAssignmentRepository assignments,
            PrimeSuperAdminProperties properties) {
        this.users = users;
        this.roles = roles;
        this.assignments = assignments;
        this.properties = properties;
    }

    @Transactional
    public PrimeSuperAdminProvisioningResult ensurePrimeSuperAdmin() {
        long count = users.countByPrimeSuperAdminTrue();
        if (count > 1) {
            throw new SecurityConfigurationException(
                    "Database contains more than one prime super administrator");
        }

        var existing = users.findByPrimeSuperAdminTrue();
        if (existing.isPresent()) {
            UserAccount user = existing.get();
            return new PrimeSuperAdminProvisioningResult(
                    user.getId(), user.getUsername(), false);
        }

        if (!properties.isEnabled()) {
            log.warn("Prime super administrator bootstrap is disabled and no prime administrator exists");
            return new PrimeSuperAdminProvisioningResult(null, null, false);
        }

        BootstrapIdentity identity = validateAndNormalize();
        ensureIdentityIsUnused(identity);

        Instant now = Instant.now();
        UserAccount user = new UserAccount();
        user.setPersonId(optionalUuid(properties.getPersonId(), "PRIME_SUPER_ADMIN_PERSON_ID"));
        user.setUsername(properties.getUsername().trim());
        user.setNormalizedUsername(identity.username());
        user.setDisplayName(properties.getDisplayName().trim());
        user.setEmail(properties.getEmail().trim());
        user.setNormalizedEmail(identity.email());
        user.setMobileNumber(properties.getMobile().trim());
        user.setNormalizedMobile(identity.mobile());
        user.setUserType(UserType.PLATFORM_ADMIN);
        user.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        user.setOrganizationId(optionalUuid(
                properties.getOrganizationId(), "PRIME_SUPER_ADMIN_ORGANIZATION_ID"));
        user.setPrimaryHospitalId(optionalUuid(
                properties.getPrimaryHospitalId(), "PRIME_SUPER_ADMIN_PRIMARY_HOSPITAL_ID"));
        user.setOtpLoginEnabled(true);
        user.setPasswordLoginEnabled(false);
        user.setFirstLoginSetupRequired(true);
        user.setEmailVerified(properties.isEmailVerified());
        user.setMobileVerified(properties.isMobileVerified());
        user.setEmailVerifiedAt(properties.isEmailVerified() ? now : null);
        user.setMobileVerifiedAt(properties.isMobileVerified() ? now : null);
        user.setPrimeSuperAdmin(true);
        user.setRegisteredAt(now);
        user = users.save(user);

        assignPlatformAdminRole(user, now);

        log.warn(
                "Prime super administrator created in first-login setup state userId={} username={}",
                user.getId(),
                user.getUsername());
        return new PrimeSuperAdminProvisioningResult(
                user.getId(), user.getUsername(), true);
    }

    private void assignPlatformAdminRole(UserAccount user, Instant now) {
        Role role = roles.findByCodeIgnoreCase(PLATFORM_ADMIN_ROLE)
                .orElseThrow(() -> new SecurityConfigurationException(
                        "System role PLATFORM_ADMIN is missing"));
        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserAccountId(user.getId());
        assignment.setRoleId(role.getId());
        assignment.setEffectiveFrom(now);
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedBy(user.getId());
        assignment.setCreatedBy(user.getId());
        assignments.save(assignment);
    }

    private BootstrapIdentity validateAndNormalize() {
        require(properties.getUsername(), "PRIME_SUPER_ADMIN_USERNAME");
        require(properties.getDisplayName(), "PRIME_SUPER_ADMIN_DISPLAY_NAME");
        require(properties.getEmail(), "PRIME_SUPER_ADMIN_EMAIL");
        require(properties.getMobile(), "PRIME_SUPER_ADMIN_MOBILE");

        if (!properties.isEmailVerified() && !properties.isMobileVerified()) {
            throw new SecurityConfigurationException(
                    "At least one Prime Super Administrator contact must be marked verified so the first-login OTP can be delivered");
        }

        String username = IdentityNormalizer.username(properties.getUsername());
        String email = IdentityNormalizer.email(properties.getEmail());
        String mobile = IdentityNormalizer.mobile(properties.getMobile());
        if (username == null || username.length() < 4) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_USERNAME must contain at least 4 valid characters");
        }
        if (email == null || !email.contains("@")) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_EMAIL must be a valid email address");
        }
        if (mobile == null || !mobile.matches("^[+]?[0-9]{8,15}$")) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_MOBILE must be a valid mobile number");
        }
        return new BootstrapIdentity(username, email, mobile);
    }

    private void ensureIdentityIsUnused(BootstrapIdentity identity) {
        if (users.existsByNormalizedUsername(identity.username())) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_USERNAME is already used by a non-prime account");
        }
        if (users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, identity.email())) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_EMAIL is already used by another staff or administrator account");
        }
        if (users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, identity.mobile())) {
            throw new SecurityConfigurationException(
                    "PRIME_SUPER_ADMIN_MOBILE is already used by another staff or administrator account");
        }
    }

    private UUID optionalUuid(String value, String environmentName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException exception) {
            throw new SecurityConfigurationException(
                    environmentName + " must contain a valid UUID");
        }
    }

    private void require(String value, String environmentName) {
        if (value == null || value.isBlank()) {
            throw new SecurityConfigurationException(
                    environmentName + " must be configured when no prime super administrator exists");
        }
    }

    private record BootstrapIdentity(String username, String email, String mobile) { }
}
