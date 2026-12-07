package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.request.CreateStaffUserRequest;
import com.tattvamedha.moms.auth.dto.request.UpdateAccountStatusRequest;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.mapper.UserMapper;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.UserService;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserServiceImpl implements UserService {
    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final UserRoleAssignmentRepository assignments;
    private final UserMapper mapper;
    private final SecurityEventService events;

    public UserServiceImpl(
            UserAccountRepository users,
            RoleRepository roles,
            UserRoleAssignmentRepository assignments,
            UserMapper mapper,
            SecurityEventService events) {
        this.users = users;
        this.roles = roles;
        this.assignments = assignments;
        this.mapper = mapper;
        this.events = events;
    }

    @Override
    @Transactional
    public UserResponse createStaff(CreateStaffUserRequest request, UUID actorId) {
        UserAccount actor = users.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException("Creating administrator account not found"));
        validateStaffCreationScope(actor, request);
        String username = IdentityNormalizer.username(request.username());
        String email = IdentityNormalizer.email(request.email());
        String mobile = IdentityNormalizer.mobile(request.mobileNumber());
        if (users.existsByNormalizedUsername(username)) {
            throw new ConflictException("Username already exists");
        }
        if (email != null && users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, email)) {
            throw new ConflictException("Another staff or administrator account already uses this email");
        }
        if (mobile != null && users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, mobile)) {
            throw new ConflictException("Another staff or administrator account already uses this mobile number");
        }
        if (email == null && mobile == null) {
            throw new InvalidRequestException("Staff account requires an email or mobile number for OTP activation");
        }
        Set<UUID> requestedRoleIds = request.roleIds();
        List<Role> resolvedRoles = new ArrayList<>();
        roles.findAllById(requestedRoleIds).forEach(resolvedRoles::add);
        if (resolvedRoles.size() != requestedRoleIds.size()) {
            throw new InvalidRequestException("One or more staff role IDs are invalid");
        }
        if (resolvedRoles.stream().anyMatch(role ->
                role.getStatus() != com.tattvamedha.moms.auth.entity.enums.RoleStatus.ACTIVE)) {
            throw new InvalidRequestException("Only active roles may be assigned to staff accounts");
        }

        UserAccount user = new UserAccount();
        user.setPersonId(request.personId());
        user.setUsername(request.username().trim());
        user.setNormalizedUsername(username);
        user.setDisplayName(request.displayName().trim());
        user.setEmail(request.email());
        user.setNormalizedEmail(email);
        user.setMobileNumber(request.mobileNumber());
        user.setNormalizedMobile(mobile);
        user.setUserType(UserType.STAFF);
        user.setOrganizationId(request.organizationId());
        user.setPrimaryHospitalId(request.primaryHospitalId());
        user.setOtpLoginEnabled(true);
        user.setPasswordLoginEnabled(false);
        user.setFirstLoginSetupRequired(true);
        user.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        user.setCreatedBy(actorId);
        user.setRegisteredAt(Instant.now());
        user = users.save(user);

        for (Role role : resolvedRoles) {
            UserRoleAssignment assignment = new UserRoleAssignment();
            assignment.setUserAccountId(user.getId());
            assignment.setRoleId(role.getId());
            assignment.setOrganizationId(request.organizationId());
            assignment.setHospitalId(request.primaryHospitalId());
            assignment.setDepartmentId(request.departmentId());
            assignment.setEffectiveFrom(Instant.now());
            assignment.setStatus(AssignmentStatus.ACTIVE);
            assignment.setAssignedBy(actorId);
            assignment.setCreatedBy(actorId);
            assignments.save(assignment);
        }

        events.record(user.getId(), SecurityEventType.STAFF_ACCOUNT_CREATED,
                SecurityEventSeverity.INFO, "Staff account created by hospital administration", systemMetadata());
        log.info("Staff account created userId={} organizationId={} hospitalId={} actorId={}",
                user.getId(), request.organizationId(), request.primaryHospitalId(), actorId);
        return mapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse createSuperAdmin(com.tattvamedha.moms.auth.dto.request.CreateSuperAdminRequest request, UUID actorId) {
        UserAccount actor = users.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException("Creating administrator account not found"));
        if (!actor.isPrimeSuperAdmin() || !actor.isActive()) {
            throw new com.tattvamedha.moms.auth.exception.AccessPolicyViolationException(
                    "Only the Prime Super Administrator can create super administrators");
        }
        var level = request.level();
        boolean hospitalLevel = level == com.tattvamedha.moms.auth.dto.request.CreateSuperAdminRequest.SuperAdminLevel.HOSPITAL_SUPER_ADMIN;
        if (hospitalLevel && request.primaryHospitalId() == null) {
            throw new InvalidRequestException("A Hospital Super Admin needs a hospital");
        }
        if (!hospitalLevel && request.primaryHospitalId() != null) {
            throw new InvalidRequestException("A Tenant Super Admin covers the whole tenant; do not choose a hospital");
        }

        String username = IdentityNormalizer.username(request.username());
        String email = IdentityNormalizer.email(request.email());
        String mobile = IdentityNormalizer.mobile(request.mobileNumber());
        if (email == null && mobile == null) {
            throw new InvalidRequestException("An email or mobile number is required for the first sign-in OTP");
        }
        if (users.existsByNormalizedUsername(username)) {
            throw new ConflictException("Username already exists");
        }
        if (email != null && users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, email)) {
            throw new ConflictException("Another staff or administrator account already uses this email");
        }
        if (mobile != null && users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, mobile)) {
            throw new ConflictException("Another staff or administrator account already uses this mobile number");
        }
        Role role = roles.findByCodeIgnoreCase(level.roleCode())
                .orElseThrow(() -> new InvalidRequestException("The selected role is not available. Refresh the page and try again."));
        if (role.getStatus() != com.tattvamedha.moms.auth.entity.enums.RoleStatus.ACTIVE) {
            throw new InvalidRequestException("The selected role is not active.");
        }

        Instant now = Instant.now();
        UserAccount user = new UserAccount();
        user.setUsername(request.username().trim());
        user.setNormalizedUsername(username);
        user.setDisplayName(request.displayName().trim());
        user.setEmail(email == null ? null : request.email().trim());
        user.setNormalizedEmail(email);
        user.setMobileNumber(mobile == null ? null : request.mobileNumber().trim());
        user.setNormalizedMobile(mobile);
        user.setUserType(UserType.STAFF);
        user.setOrganizationId(request.organizationId());
        user.setPrimaryHospitalId(hospitalLevel ? request.primaryHospitalId() : null);
        user.setOtpLoginEnabled(true);
        user.setPasswordLoginEnabled(false);
        user.setFirstLoginSetupRequired(true);
        user.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        user.setCreatedBy(actorId);
        user.setRegisteredAt(now);
        user = users.save(user);

        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserAccountId(user.getId());
        assignment.setRoleId(role.getId());
        assignment.setOrganizationId(request.organizationId());
        assignment.setHospitalId(hospitalLevel ? request.primaryHospitalId() : null);
        assignment.setEffectiveFrom(now);
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedBy(actorId);
        assignment.setCreatedBy(actorId);
        assignments.save(assignment);

        events.record(user.getId(), SecurityEventType.STAFF_ACCOUNT_CREATED, SecurityEventSeverity.WARNING,
                level.roleCode() + " created by the Prime Super Administrator"
                        + (request.reason() == null || request.reason().isBlank() ? "" : ". Reason: " + request.reason().trim()),
                systemMetadata());
        log.warn("Super administrator created userId={} role={} organizationId={} hospitalId={} actorId={}",
                user.getId(), level.roleCode(), request.organizationId(), user.getPrimaryHospitalId(), actorId);
        return mapper.toResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return mapper.toResponse(users.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found")));
    }

    @Override
    @Transactional
    public UserResponse updateOwnProfile(UUID userId, com.tattvamedha.moms.auth.dto.request.UpdateProfileRequest request) {
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        if (user.isAdministrationManaged()) {
            throw new InvalidRequestException(
                    "Your name is managed by Staff Administration. Ask an administrator to change it");
        }
        String displayName = request.displayName().trim();
        if (!displayName.equals(user.getDisplayName())) {
            user.setDisplayName(displayName);
            user.setUpdatedBy(userId);
            users.save(user);
            events.record(userId, SecurityEventType.PROFILE_UPDATED, SecurityEventSeverity.INFO,
                    "Display name updated", systemMetadata());
        }
        return mapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateStatus(UUID id, UpdateAccountStatusRequest request, UUID actorId) {
        UserAccount user = users.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        AccountStatus previous = user.getAccountStatus();
        user.setAccountStatus(request.status());
        if (request.status() == AccountStatus.ACTIVE) {
            if (user.isFirstLoginSetupRequired()) {
                throw new InvalidRequestException(
                        "Account cannot be activated until first-login password setup is completed");
            }
            user.setLockedUntil(null);
            user.setFailedLoginCount(0);
        }
        user.setUpdatedBy(actorId);
        events.record(id, SecurityEventType.ACCOUNT_STATUS_CHANGED, SecurityEventSeverity.WARNING,
                "Account status changed from " + previous + " to " + request.status()
                        + ". Reason: " + request.reason(), systemMetadata());
        log.warn("Account status changed userId={} from={} to={} actorId={}",
                id, previous, request.status(), actorId);
        return mapper.toResponse(user);
    }

    private void validateStaffCreationScope(
            UserAccount actor, CreateStaffUserRequest request) {
        if (!actor.isActive()) {
            throw new InvalidRequestException("Creating administrator account is not active");
        }
        if (actor.getUserType() == UserType.PLATFORM_ADMIN) {
            return;
        }
        if (!java.util.Objects.equals(actor.getOrganizationId(), request.organizationId())) {
            throw new InvalidRequestException(
                    "Administrators may create staff only inside their own organization");
        }
        // A tenant-level administrator (no primary hospital) covers every hospital of the tenant.
        if (actor.getPrimaryHospitalId() != null
                && !java.util.Objects.equals(actor.getPrimaryHospitalId(), request.primaryHospitalId())) {
            throw new InvalidRequestException(
                    "Hospital administrators may create staff only for their assigned hospital");
        }
    }

    private ClientRequestMetadata systemMetadata() {
        return new ClientRequestMetadata("SYSTEM", null, null, "SYSTEM", null);
    }
}
