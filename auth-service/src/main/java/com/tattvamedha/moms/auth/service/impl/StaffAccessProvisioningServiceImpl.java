package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.request.StaffAccessProvisioningRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAccessStateRequest;
import com.tattvamedha.moms.auth.dto.response.StaffAccessProvisioningResponse;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.StaffAuthorityGrant;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import com.tattvamedha.moms.auth.exception.StaffProvisioningConflictException;
import com.tattvamedha.moms.auth.exception.StaffProvisioningValidationException;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.StaffAuthorityGrantRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.StaffAccessProvisioningService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import com.tattvamedha.moms.auth.util.MaskingUtils;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import jakarta.persistence.EntityManager;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently creates and synchronizes Auth identities for hospital staff.
 *
 * <p>Administration Service remains the owner of employee/professional data.
 * Auth Service owns credentials, account state, sessions and effective JWT
 * authorization claims.</p>
 */
@Service
public class StaffAccessProvisioningServiceImpl
        implements StaffAccessProvisioningService {

    private static final Logger log =
            LoggerFactory.getLogger(StaffAccessProvisioningServiceImpl.class);

    private static final Pattern ROLE_PATTERN =
            Pattern.compile("[A-Z][A-Z0-9_]{1,99}");
    private static final Pattern AUTHORITY_PATTERN =
            Pattern.compile("[a-z0-9][a-z0-9._:-]{1,159}");

    /**
     * Roles that Administration Service is allowed to synchronize to a staff identity.
     * Platform/tenant super-admin roles are deliberately excluded from this boundary.
     */
    private static final Set<String> GRANTABLE_STAFF_ROLES = Set.of(
            "STAFF",
            "DOCTOR", "HOD", "NURSE", "PHARMACIST",
            "LAB_TECHNICIAN", "RADIOLOGY_TECHNICIAN", "THERAPIST",
            "PHYSIOTHERAPIST", "DIETITIAN", "COUNSELLOR", "PARAMEDIC",
            "HOSPITAL_ADMIN", "DEPARTMENT_ADMIN", "ADMINISTRATOR",
            "RECEPTIONIST", "HR", "FINANCE", "BILLING", "IT",
            "SECURITY", "HOUSEKEEPING", "DRIVER", "SUPPORT_STAFF", "OTHER",
            // Swasthya HMS clinical / operational roles (auth migration V19).
            "SURGEON", "EMERGENCY_STAFF", "PATHOLOGIST", "RADIOLOGIST", "BILLING_STAFF",
            "BILLING_SUPERVISOR", "FINANCE_STAFF", "INVENTORY_MANAGER", "PROCUREMENT_APPROVER",
            "MEDICAL_SUPERINTENDENT", "AUDITOR", "INTEGRATION_ADMIN",
            // Ward nursing (auth migration V37): ward in-charge / nursing supervisor.
            "SENIOR_NURSE");

    private static final Set<String> INVITATION_CHANNELS = Set.of(
            "NONE", "EMAIL", "SMS", "EMAIL_AND_SMS");

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final UserRoleAssignmentRepository roleAssignments;
    private final StaffAuthorityGrantRepository staffAuthorities;
    private final TokenSessionService sessions;
    private final SecurityEventService events;
    private final EntityManager entityManager;

    public StaffAccessProvisioningServiceImpl(
            UserAccountRepository users,
            RoleRepository roles,
            UserRoleAssignmentRepository roleAssignments,
            StaffAuthorityGrantRepository staffAuthorities,
            TokenSessionService sessions,
            SecurityEventService events,
            EntityManager entityManager) {
        this.users = users;
        this.roles = roles;
        this.roleAssignments = roleAssignments;
        this.staffAuthorities = staffAuthorities;
        this.sessions = sessions;
        this.events = events;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public StaffAccessProvisioningResponse provision(
            StaffAccessProvisioningRequest request,
            ClientRequestMetadata metadata) {

        validateRequestShape(request);

        Set<String> businessRoles = normalizeRoles(request.roles());
        if (businessRoles.isEmpty()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_ROLE_REQUIRED",
                    "At least one staff business role must be selected before Auth provisioning",
                    "roles");
        }
        validateGrantableRoles(businessRoles, request.tenantId(), request.hospitalId());

        Set<String> requestedRoles = new LinkedHashSet<>(businessRoles);
        requestedRoles.add("STAFF");

        Set<String> requestedAuthorities =
                normalizeAuthorities(request.authorities());
        if (requestedAuthorities.isEmpty()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_PERMISSION_REQUIRED",
                    "At least one module authority must be selected before Auth provisioning",
                    "authorities");
        }

        /*
         * Acquire deterministic PostgreSQL transaction locks before any identity
         * lookup or creation.  This serializes concurrent requests that target
         * the same staff/person/contact and closes the race between preflight
         * uniqueness checks and INSERT/UPDATE statements.
         */
        acquireProvisioningLocks(request);

        ProvisioningPreflight preflight = preflight(
                request, requestedRoles);

        UserAccount user = preflight.existingUser() == null
                ? newStaffAccount(request)
                : preflight.existingUser();
        boolean created = user.getId() == null;
        UUID userIdBeforeSave = user.getId();

        Set<String> previousAuthorities = userIdBeforeSave == null
                ? Set.of()
                : staffAuthorities.findAllByUserAccountId(userIdBeforeSave).stream()
                        .map(StaffAuthorityGrant::getAuthorityCode)
                        .map(this::normalizeAuthority)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Set<String> previousRoles = userIdBeforeSave == null
                ? Set.of()
                : effectiveRoleCodes(userIdBeforeSave);

        UUID previousTenantId = user.getOrganizationId();
        UUID previousHospitalId = user.getPrimaryHospitalId();
        UUID previousDepartmentId = user.getPrimaryDepartmentId();
        boolean previousWeb = user.isWebAccessEnabled();
        boolean previousMobile = user.isMobileAccessEnabled();

        synchronizeIdentity(user, request);

        // saveAndFlush surfaces identity/contact uniqueness problems before any
        // role/authority audit event can claim that synchronization succeeded.
        user = users.saveAndFlush(user);

        synchronizeRoles(
                user, request, requestedRoles, preflight.roleCatalog());
        synchronizeAuthorities(user, requestedAuthorities);

        // Flush all provisioning writes before recording success.  If a database
        // constraint is violated, the request fails here and the entire transaction
        // rolls back without a misleading STAFF_ACCESS_SYNCHRONIZED event.
        roleAssignments.flush();
        staffAuthorities.flush();
        users.flush();

        boolean authorizationChanged =
                !requestedAuthorities.equals(previousAuthorities)
                || !requestedRoles.equals(previousRoles);
        boolean scopeChanged =
                !Objects.equals(previousTenantId, request.tenantId())
                || !Objects.equals(previousHospitalId, request.hospitalId())
                || !Objects.equals(previousDepartmentId, request.departmentId());
        boolean channelReduced =
                (previousWeb && !request.webAccessEnabled())
                || (previousMobile && !request.mobileAccessEnabled());

        if (!created && (authorizationChanged || scopeChanged || channelReduced)) {
            sessions.revokeAllForUser(
                    user.getId(),
                    "Administration synchronized a changed staff access policy",
                    metadata);
        }

        SecurityEventType eventType = created
                ? SecurityEventType.STAFF_ACCESS_PROVISIONED
                : SecurityEventType.STAFF_ACCESS_SYNCHRONIZED;
        events.record(
                user.getId(),
                eventType,
                SecurityEventSeverity.INFO,
                "Administration synchronized staff access roles="
                        + requestedRoles.size()
                        + ", authorities=" + requestedAuthorities.size()
                        + ", web=" + request.webAccessEnabled()
                        + ", mobile=" + request.mobileAccessEnabled(),
                metadata);

        String status = user.isFirstLoginSetupRequired()
                ? "PENDING_ACTIVATION"
                : "ACTIVE";
        String masked = destinationMasked(user);

        log.info(
                "Staff access synchronized staffId={} authUserId={} created={} status={} web={} mobile={} roles={} authorities={}",
                request.staffId(), user.getId(), created, status,
                request.webAccessEnabled(), request.mobileAccessEnabled(),
                requestedRoles.size(), requestedAuthorities.size());

        return new StaffAccessProvisioningResponse(
                user.getId(),
                status,
                masked);
    }

    @Override
    @Transactional
    public void suspend(
            StaffAccessStateRequest request,
            ClientRequestMetadata metadata) {

        UserAccount user = requireMatchingStaffUser(request);
        if (user.isPrimeSuperAdmin()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_PRIME_ADMIN_PROTECTED",
                    "Prime super administrator cannot be managed as staff",
                    "staffId");
        }

        user.setAccountStatus(AccountStatus.SUSPENDED);
        users.save(user);
        sessions.revokeAllForUser(
                user.getId(),
                "Administration suspended staff portal/mobile access",
                metadata);
        events.record(
                user.getId(),
                SecurityEventType.STAFF_ACCESS_SUSPENDED,
                SecurityEventSeverity.WARNING,
                "Staff access suspended by Administration Service",
                metadata);
        log.warn(
                "Staff access suspended staffId={} authUserId={}",
                request.staffId(), request.authUserId());
    }

    @Override
    @Transactional
    public void revoke(
            StaffAccessStateRequest request,
            ClientRequestMetadata metadata) {

        UserAccount user = requireMatchingStaffUser(request);
        if (user.isPrimeSuperAdmin()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_PRIME_ADMIN_PROTECTED",
                    "Prime super administrator cannot be managed as staff",
                    "staffId");
        }

        user.setAccountStatus(AccountStatus.DISABLED);
        user.setWebAccessEnabled(false);
        user.setMobileAccessEnabled(false);
        users.save(user);
        sessions.revokeAllForUser(
                user.getId(),
                "Administration revoked staff portal/mobile access",
                metadata);
        events.record(
                user.getId(),
                SecurityEventType.STAFF_ACCESS_REVOKED,
                SecurityEventSeverity.WARNING,
                "Staff access revoked by Administration Service",
                metadata);
        log.warn(
                "Staff access revoked staffId={} authUserId={}",
                request.staffId(), request.authUserId());
    }

    private void validateRequestShape(StaffAccessProvisioningRequest request) {
        if (request == null) {
            throw new StaffProvisioningValidationException(
                    "STAFF_PROVISIONING_REQUEST_REQUIRED",
                    "Staff provisioning request is required",
                    null);
        }
        if (!request.webAccessEnabled() && !request.mobileAccessEnabled()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_ACCESS_CHANNEL_REQUIRED",
                    "At least one of webAccessEnabled or mobileAccessEnabled must be true",
                    "webAccessEnabled");
        }
        if (request.displayName() == null || request.displayName().isBlank()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_DISPLAY_NAME_REQUIRED",
                    "Staff display name is required",
                    "displayName");
        }
        if (request.displayName().trim().length() > 200) {
            throw new StaffProvisioningValidationException(
                    "STAFF_DISPLAY_NAME_TOO_LONG",
                    "Staff display name must not exceed 200 characters",
                    "displayName");
        }
        if (request.employeeCode() == null || request.employeeCode().isBlank()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_EMPLOYEE_CODE_REQUIRED",
                    "Employee code is required",
                    "employeeCode");
        }
        if (request.employeeCode().trim().length() > 100) {
            throw new StaffProvisioningValidationException(
                    "STAFF_EMPLOYEE_CODE_TOO_LONG",
                    "Employee code must not exceed 100 characters",
                    "employeeCode");
        }

        String normalizedEmail = IdentityNormalizer.email(request.workEmail());
        String normalizedMobile = IdentityNormalizer.mobile(request.mobile());
        if (normalizedEmail == null && normalizedMobile == null) {
            throw new StaffProvisioningValidationException(
                    "STAFF_CONTACT_REQUIRED",
                    "Staff provisioning requires a work email or mobile number",
                    "workEmail");
        }
        if (normalizedMobile != null
                && !normalizedMobile.matches("^[+]?[0-9]{8,15}$")) {
            throw new StaffProvisioningValidationException(
                    "STAFF_MOBILE_INVALID",
                    "Mobile number must contain 8 to 15 digits and may start with +",
                    "mobile");
        }

        String channel = normalizeInvitationChannel(request.invitationChannel());
        if (!INVITATION_CHANNELS.contains(channel)) {
            throw new StaffProvisioningValidationException(
                    "STAFF_INVITATION_CHANNEL_INVALID",
                    "Unsupported invitation channel: " + request.invitationChannel(),
                    "invitationChannel");
        }
        if (request.sendInvitation()) {
            if (("EMAIL".equals(channel) || "EMAIL_AND_SMS".equals(channel))
                    && normalizedEmail == null) {
                throw new StaffProvisioningValidationException(
                        "STAFF_INVITATION_EMAIL_REQUIRED",
                        "The selected activation channel requires a work email",
                        "workEmail");
            }
            if (("SMS".equals(channel) || "EMAIL_AND_SMS".equals(channel))
                    && normalizedMobile == null) {
                throw new StaffProvisioningValidationException(
                        "STAFF_INVITATION_MOBILE_REQUIRED",
                        "The selected activation channel requires a mobile number",
                        "mobile");
            }
        }
    }

    /**
     * Built-in staff roles, plus hospital roles an organisation created itself (Access & Permissions → roles).
     * Platform, organisation and system administrator roles are never grantable here.
     */
    private void validateGrantableRoles(Set<String> roleCodes, java.util.UUID tenantId, java.util.UUID hospitalId) {
        for (String roleCode : roleCodes) {
            if (GRANTABLE_STAFF_ROLES.contains(roleCode) || isGrantableCustomRole(roleCode, tenantId, hospitalId)) {
                continue;
            }
            throw new StaffProvisioningValidationException(
                    "STAFF_ROLE_NOT_GRANTABLE",
                    "One of the selected roles cannot be given to staff from this screen.",
                    "roles");
        }
    }

    /**
     * Organisation/hospital roles may be given through staff access only inside their owner (a hospital's role only in
     * that hospital) and only below the hospital-administrator level: administrative roles are assigned through
     * Access & Permissions, where the assigner's own level is checked.
     */
    private boolean isGrantableCustomRole(String roleCode, java.util.UUID tenantId, java.util.UUID hospitalId) {
        return roles.findByCodeIgnoreCase(roleCode)
                .filter(role -> !role.isSystemDefined())
                .filter(role -> role.getStatus() == RoleStatus.ACTIVE)
                .filter(role -> "HOSPITAL".equals(role.getAssignableScope()))
                .filter(role -> role.getOwnerTenantId() == null || role.getOwnerTenantId().equals(tenantId))
                .filter(role -> role.getOwnerHospitalId() == null || role.getOwnerHospitalId().equals(hospitalId))
                .filter(role -> role.getAdminLevel() < com.tattvamedha.moms.auth.authz.RoleLevels.HOSPITAL_ADMIN)
                .isPresent();
    }

    private ProvisioningPreflight preflight(
            StaffAccessProvisioningRequest request,
            Set<String> requestedRoles) {

        UserAccount existing = resolveExistingIdentity(request);
        verifyIdentityContactsAvailable(existing, request);

        Map<String, Role> roleCatalog = requestedRoles.stream()
                .collect(Collectors.toMap(
                        Function.identity(),
                        this::requireActiveCatalogRole,
                        (first, second) -> first,
                        java.util.LinkedHashMap::new));

        return new ProvisioningPreflight(existing, roleCatalog);
    }

    private UserAccount resolveExistingIdentity(
            StaffAccessProvisioningRequest request) {

        UserAccount byStaff = users.findByStaffId(request.staffId()).orElse(null);
        UserAccount byPerson = request.personId() == null
                ? null
                : users.findByPersonId(request.personId()).orElse(null);

        if (byStaff != null && byPerson != null
                && !byStaff.getId().equals(byPerson.getId())) {
            throw new StaffProvisioningConflictException(
                    "STAFF_IDENTITY_BINDING_CONFLICT",
                    "staffId and personId resolve to different authentication accounts",
                    "personId");
        }

        UserAccount resolved = byStaff != null ? byStaff : byPerson;
        if (resolved == null) {
            return null;
        }

        requireStaffIdentity(resolved, request.staffId());

        if (resolved.getStaffId() != null
                && !resolved.getStaffId().equals(request.staffId())) {
            throw new StaffProvisioningConflictException(
                    "STAFF_ID_ALREADY_LINKED",
                    "Authentication account is already linked to another staff record",
                    "staffId");
        }
        if (request.personId() != null
                && resolved.getPersonId() != null
                && !resolved.getPersonId().equals(request.personId())) {
            throw new StaffProvisioningConflictException(
                    "STAFF_PERSON_ALREADY_LINKED",
                    "Authentication account is already linked to another person record",
                    "personId");
        }
        if (resolved.getAccountStatus() == AccountStatus.ARCHIVED) {
            throw new StaffProvisioningValidationException(
                    "STAFF_AUTH_ACCOUNT_ARCHIVED",
                    "Archived staff authentication accounts cannot be re-provisioned",
                    "staffId");
        }
        return resolved;
    }

    private void verifyIdentityContactsAvailable(
            UserAccount resolved,
            StaffAccessProvisioningRequest request) {

        String username = staffUsername(request.staffId());
        String normalizedUsername = IdentityNormalizer.username(username);
        String normalizedEmail = IdentityNormalizer.email(request.workEmail());
        String normalizedMobile = IdentityNormalizer.mobile(request.mobile());

        ensureSameOrAvailable(
                resolved,
                users.findByNormalizedUsername(normalizedUsername).orElse(null),
                "STAFF_USERNAME_CONFLICT",
                "The deterministic staff username is already used by another authentication account",
                "staffId");
        if (normalizedEmail != null) {
            ensureSameOrAvailable(
                    resolved,
                    users.findByEmail(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, normalizedEmail).orElse(null),
                    "STAFF_EMAIL_ALREADY_IN_USE",
                    "Work email is already used by another staff or administrator account",
                    "workEmail");
        }
        if (normalizedMobile != null) {
            ensureSameOrAvailable(
                    resolved,
                    users.findByMobile(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, normalizedMobile).orElse(null),
                    "STAFF_MOBILE_ALREADY_IN_USE",
                    "Mobile number is already used by another staff or administrator account",
                    "mobile");
        }
    }

    private void ensureSameOrAvailable(
            UserAccount resolved,
            UserAccount occupiedBy,
            String code,
            String message,
            String field) {
        if (occupiedBy == null) return;
        if (resolved != null && occupiedBy.getId().equals(resolved.getId())) return;
        throw new StaffProvisioningConflictException(code, message, field);
    }

    private Role requireActiveCatalogRole(String roleCode) {
        Role role = roles.findByCodeIgnoreCase(roleCode)
                .orElseThrow(() -> new SecurityConfigurationException(
                        "A selected staff role is missing from the role catalogue."));
        if (role.getStatus() != RoleStatus.ACTIVE) {
            throw new SecurityConfigurationException(
                    "A selected staff role is not active.");
        }
        return role;
    }

    private void acquireProvisioningLocks(
            StaffAccessProvisioningRequest request) {
        Set<String> keys = new java.util.TreeSet<>();
        keys.add("staff:" + request.staffId());
        keys.add("username:" + staffUsername(request.staffId()));
        if (request.personId() != null) {
            keys.add("person:" + request.personId());
        }
        String email = IdentityNormalizer.email(request.workEmail());
        String mobile = IdentityNormalizer.mobile(request.mobile());
        if (email != null) keys.add("email:" + email);
        if (mobile != null) keys.add("mobile:" + mobile);

        for (String key : keys) {
            entityManager.createNativeQuery(
                            "SELECT pg_advisory_xact_lock(hashtextextended(CAST(:lockKey AS text), 0))")
                    .setParameter("lockKey", key)
                    .getSingleResult();
        }
    }

    private UserAccount newStaffAccount(
            StaffAccessProvisioningRequest request) {
        UserAccount created = new UserAccount();
        String username = staffUsername(request.staffId());
        created.setUsername(username);
        created.setNormalizedUsername(IdentityNormalizer.username(username));
        created.setUserType(UserType.STAFF);
        created.setOtpLoginEnabled(true);
        created.setPasswordLoginEnabled(false);
        created.setFirstLoginSetupRequired(true);
        created.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        created.setRegisteredAt(Instant.now());
        created.setWebAccessEnabled(request.webAccessEnabled());
        created.setMobileAccessEnabled(request.mobileAccessEnabled());
        created.setAdministrationManaged(true);
        return created;
    }

    private String staffUsername(UUID staffId) {
        return "staff-" + staffId;
    }

    private String normalizeInvitationChannel(String value) {
        if (value == null || value.isBlank()) return "NONE";
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private record ProvisioningPreflight(
            UserAccount existingUser,
            Map<String, Role> roleCatalog) { }

    private void requireStaffIdentity(UserAccount user, UUID staffId) {
        if (user.isPrimeSuperAdmin()
                || user.getUserType() != UserType.STAFF) {
            throw new StaffProvisioningConflictException(
                    "STAFF_IDENTITY_TYPE_CONFLICT",
                    "The resolved authentication account is not a staff identity",
                    "staffId");
        }
        if (user.getStaffId() != null
                && !user.getStaffId().equals(staffId)) {
            throw new StaffProvisioningConflictException(
                    "STAFF_ID_ALREADY_LINKED",
                    "Authentication account is linked to another staff record",
                    "staffId");
        }
    }

    private void synchronizeIdentity(
            UserAccount user,
            StaffAccessProvisioningRequest request) {

        String normalizedEmail = IdentityNormalizer.email(request.workEmail());
        String normalizedMobile = IdentityNormalizer.mobile(request.mobile());

        if (!Objects.equals(user.getNormalizedEmail(), normalizedEmail)) {
            user.setEmailVerified(false);
            user.setEmailVerifiedAt(null);
        }
        if (!Objects.equals(user.getNormalizedMobile(), normalizedMobile)) {
            user.setMobileVerified(false);
            user.setMobileVerifiedAt(null);
        }

        user.setStaffId(request.staffId());
        // Administration can provision legacy staff rows that do not yet carry
        // a Person link. Never erase an existing Auth person binding with null.
        if (request.personId() != null) {
            user.setPersonId(request.personId());
        }
        user.setDisplayName(request.displayName().trim());
        user.setEmail(blankToNull(request.workEmail()));
        user.setNormalizedEmail(normalizedEmail);
        user.setMobileNumber(blankToNull(request.mobile()));
        user.setNormalizedMobile(normalizedMobile);
        user.setOrganizationId(request.tenantId());
        user.setPrimaryHospitalId(request.hospitalId());
        user.setPrimaryDepartmentId(request.departmentId());
        user.setWebAccessEnabled(request.webAccessEnabled());
        user.setMobileAccessEnabled(request.mobileAccessEnabled());
        user.setAdministrationManaged(true);
        user.setOtpLoginEnabled(true);

        if (user.getAccountStatus() == AccountStatus.SUSPENDED
                || user.getAccountStatus() == AccountStatus.DISABLED
                || user.getAccountStatus() == AccountStatus.PENDING_ACTIVATION) {
            user.setAccountStatus(
                    user.isFirstLoginSetupRequired()
                            ? AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                            : AccountStatus.ACTIVE);
        }

    }

    private void synchronizeRoles(
            UserAccount user,
            StaffAccessProvisioningRequest request,
            Set<String> desiredRoleCodes,
            Map<String, Role> roleCatalog) {

        List<UserRoleAssignment> current =
                roleAssignments.findAllByUserAccountId(user.getId());
        Set<UUID> roleIds = current.stream()
                .map(UserRoleAssignment::getRoleId)
                .collect(Collectors.toSet());
        Map<UUID, Role> existingRoles = roles.findAllById(roleIds).stream()
                .collect(Collectors.toMap(Role::getId, Function.identity()));

        Instant now = Instant.now();
        for (UserRoleAssignment assignment : current) {
            if (assignment.getStatus() != AssignmentStatus.ACTIVE
                    || !assignment.isEffective(now)) {
                continue;
            }
            Role role = existingRoles.get(assignment.getRoleId());
            String code = role == null ? null : normalizeRole(role.getCode());
            if (code == null || !desiredRoleCodes.contains(code)) {
                assignment.setStatus(AssignmentStatus.REVOKED);
                assignment.setRevokedAt(now);
                assignment.setRevokeReason(
                        "Replaced by Administration staff access synchronization");
            } else {
                assignment.setOrganizationId(request.tenantId());
                assignment.setHospitalId(request.hospitalId());
                assignment.setDepartmentId(request.departmentId());
            }
        }

        for (String roleCode : desiredRoleCodes) {
            Role role = roleCatalog.get(roleCode);
            if (role == null) {
                throw new SecurityConfigurationException(
                        "Preflight role catalog is missing required role: " + roleCode);
            }
            boolean active = current.stream().anyMatch(assignment ->
                    assignment.getRoleId().equals(role.getId())
                            && assignment.getStatus() == AssignmentStatus.ACTIVE
                            && assignment.isEffective(now));
            if (active) continue;

            UserRoleAssignment assignment = new UserRoleAssignment();
            assignment.setUserAccountId(user.getId());
            assignment.setRoleId(role.getId());
            assignment.setOrganizationId(request.tenantId());
            assignment.setHospitalId(request.hospitalId());
            assignment.setDepartmentId(request.departmentId());
            assignment.setEffectiveFrom(now);
            assignment.setStatus(AssignmentStatus.ACTIVE);
            roleAssignments.save(assignment);
        }
    }

    private void synchronizeAuthorities(
            UserAccount user,
            Set<String> desiredAuthorities) {

        List<StaffAuthorityGrant> existing =
                staffAuthorities.findAllByUserAccountId(user.getId());

        Map<String, StaffAuthorityGrant> retainedByCode =
                new java.util.LinkedHashMap<>();
        List<StaffAuthorityGrant> toDelete = new ArrayList<>();

        for (StaffAuthorityGrant grant : existing) {
            String normalized = normalizeAuthority(grant.getAuthorityCode());
            if (normalized == null
                    || !desiredAuthorities.contains(normalized)
                    || retainedByCode.containsKey(normalized)) {
                toDelete.add(grant);
                continue;
            }
            retainedByCode.put(normalized, grant);
        }

        if (!toDelete.isEmpty()) {
            staffAuthorities.deleteAllInBatch(toDelete);
        }

        List<StaffAuthorityGrant> toInsert = new ArrayList<>();
        for (String authority : desiredAuthorities) {
            if (retainedByCode.containsKey(authority)) {
                continue;
            }
            StaffAuthorityGrant grant = new StaffAuthorityGrant();
            grant.setUserAccountId(user.getId());
            grant.setAuthorityCode(authority);
            toInsert.add(grant);
        }

        if (!toInsert.isEmpty()) {
            staffAuthorities.saveAll(toInsert);
        }
    }

    private Set<String> effectiveRoleCodes(UUID userId) {
        List<UserRoleAssignment> assignments =
                roleAssignments.findAllByUserAccountId(userId);
        Set<UUID> roleIds = assignments.stream()
                .filter(assignment ->
                        assignment.getStatus() == AssignmentStatus.ACTIVE
                                && assignment.isEffective(Instant.now()))
                .map(UserRoleAssignment::getRoleId)
                .collect(Collectors.toSet());
        return roles.findAllById(roleIds).stream()
                .map(Role::getCode)
                .map(this::normalizeRole)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Set<String> normalizeRoles(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        if (values == null) return result;
        for (String value : values) {
            String code = normalizeRole(value);
            if (code == null) continue;
            if (!ROLE_PATTERN.matcher(code).matches()) {
                throw new StaffProvisioningValidationException(
                        "STAFF_ROLE_CODE_INVALID",
                        "Invalid staff role code: " + value,
                        "roles");
            }
            result.add(code);
        }
        return result;
    }

    private String normalizeRole(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim()
                .toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
    }

    private Set<String> normalizeAuthorities(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        if (values == null) return result;
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            String authority = normalizeAuthority(value);
            if (authority == null || !AUTHORITY_PATTERN.matcher(authority).matches()) {
                throw new StaffProvisioningValidationException(
                        "STAFF_AUTHORITY_CODE_INVALID",
                        "Invalid staff authority code: " + value,
                        "authorities");
            }
            if (authority.startsWith("auth.")
                    || authority.startsWith("platform.")
                    || authority.startsWith("tenant.")
                    || authority.startsWith("session.admin.")
                    || authority.startsWith("hospital.internal.")) {
                throw new StaffProvisioningValidationException(
                        "STAFF_AUTHORITY_NOT_GRANTABLE",
                        "Control-plane authority cannot be assigned as staff module access: " + value,
                        "authorities");
            }
            result.add(authority);
        }
        return result;
    }

    private String normalizeAuthority(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private UserAccount requireMatchingStaffUser(
            StaffAccessStateRequest request) {
        UserAccount user = users.findById(request.authUserId())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Staff authentication account not found"));
        requireStaffIdentity(user, request.staffId());
        if (!request.staffId().equals(user.getStaffId())) {
            throw new StaffProvisioningConflictException(
                    "STAFF_IDENTITY_MISMATCH",
                    "Staff identifier does not match the authentication account",
                    "staffId");
        }
        return user;
    }

    private String destinationMasked(UserAccount user) {
        List<String> values = new ArrayList<>();
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            values.add(MaskingUtils.mask(user.getEmail()));
        }
        if (user.getMobileNumber() != null
                && !user.getMobileNumber().isBlank()) {
            values.add(MaskingUtils.mask(user.getMobileNumber()));
        }
        return values.isEmpty() ? null : String.join(" / ", values);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String toDisplayName(String roleCode) {
        String[] words = roleCode.toLowerCase(Locale.ROOT).split("_");
        List<String> formatted = new ArrayList<>();
        for (String word : words) {
            if (word.isBlank()) continue;
            formatted.add(
                    Character.toUpperCase(word.charAt(0))
                            + word.substring(1));
        }
        return String.join(" ", formatted);
    }
}
