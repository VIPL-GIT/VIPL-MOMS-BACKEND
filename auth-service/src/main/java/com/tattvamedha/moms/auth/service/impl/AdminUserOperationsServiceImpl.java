package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.request.AdminSetPasswordRequest;
import com.tattvamedha.moms.auth.dto.request.AdminUpdateUserRequest;
import com.tattvamedha.moms.auth.dto.request.AdminUserActionRequest;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.service.PasswordService;
import com.tattvamedha.moms.auth.util.IdentityNormalizer;
import com.tattvamedha.moms.auth.dto.response.LoginAttemptResponse;
import com.tattvamedha.moms.auth.dto.response.SecurityEventResponse;
import com.tattvamedha.moms.auth.dto.response.SessionListResponse;
import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.AccessPolicyViolationException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.mapper.UserMapper;
import com.tattvamedha.moms.auth.repository.LoginAttemptRepository;
import com.tattvamedha.moms.auth.repository.SecurityEventRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.AdminUserOperationsService;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserOperationsServiceImpl implements AdminUserOperationsService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminUserOperationsServiceImpl.class);

    private final UserAccountRepository users;
    private final UserMapper mapper;
    private final TokenSessionService sessions;
    private final LoginAttemptRepository logins;
    private final SecurityEventRepository securityEvents;
    private final SecurityEventService events;
    private final PasswordService passwords;
    private UserDirectorySearch directory;

    @org.springframework.beans.factory.annotation.Autowired
    public void setDirectory(UserDirectorySearch directory) {
        this.directory = directory;
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<UserDirectorySearch.UserListItem> directory(UUID actorId,
                                                                                                  UserDirectorySearch.Criteria criteria) {
        UserAccount actor = user(actorId);
        return directory.search(actor, isPlatformScope(actor), criteria);
    }

    public AdminUserOperationsServiceImpl(
            UserAccountRepository users,
            UserMapper mapper,
            TokenSessionService sessions,
            LoginAttemptRepository logins,
            SecurityEventRepository securityEvents,
            SecurityEventService events,
            PasswordService passwords) {
        this.passwords = passwords;
        this.users = users;
        this.mapper = mapper;
        this.sessions = sessions;
        this.logins = logins;
        this.securityEvents = securityEvents;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<UserResponse> listUsers(UUID actorId,
            com.tattvamedha.moms.auth.dto.request.UserListFilter filter) {
        UserAccount actor = user(actorId);
        UUID hospitalId = null;
        UUID organizationId = null;
        if (isPlatformScope(actor)) {
            // platform administrators see every account
        } else if (actor.getPrimaryHospitalId() != null) {
            hospitalId = actor.getPrimaryHospitalId();
        } else if (actor.getOrganizationId() != null) {
            organizationId = actor.getOrganizationId();
        } else {
            log.warn("User list refused: administrator has no scope actorId={}", actorId);
            throw new AccessPolicyViolationException("Administrator has no tenant or hospital scope");
        }
        var page = users.search(hospitalId, organizationId, filter.statuses(), filter.pattern(), filter.pageable());
        log.debug("User list actorId={} hospitalId={} organizationId={} page={} size={} total={}",
                actorId, hospitalId, organizationId, filter.page(), filter.size(), page.getTotalElements());
        return com.tattvamedha.moms.common.api.PageResponse.of(page, mapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUser(UUID actorId, UUID target) {
        return mapper.toResponse(scoped(actorId, target));
    }

    @Override
    @Transactional
    public UserResponse block(UUID actorId, UUID targetId, AdminUserActionRequest request, ClientRequestMetadata metadata) {
        return status(actorId, targetId, request, AccountStatus.BLOCKED, SecurityEventType.USER_BLOCKED, metadata);
    }

    @Override
    @Transactional
    public UserResponse suspend(UUID actorId, UUID targetId, AdminUserActionRequest request, ClientRequestMetadata metadata) {
        return status(actorId, targetId, request, AccountStatus.SUSPENDED, SecurityEventType.USER_SUSPENDED, metadata);
    }

    @Override
    @Transactional
    public UserResponse unblock(UUID actorId, UUID targetId, AdminUserActionRequest request, ClientRequestMetadata metadata) {
        return status(actorId, targetId, request, AccountStatus.ACTIVE, SecurityEventType.USER_UNBLOCKED, metadata);
    }

    @Override
    @Transactional
    public UserResponse reactivate(UUID actorId, UUID targetId, AdminUserActionRequest request, ClientRequestMetadata metadata) {
        return status(actorId, targetId, request, AccountStatus.ACTIVE, SecurityEventType.USER_REACTIVATED, metadata);
    }

    @Override
    @Transactional(readOnly = true)
    public SessionListResponse sessions(UUID actorId, UUID targetId) {
        scoped(actorId, targetId);
        return sessions.listSessions(targetId, null);
    }

    @Override
    @Transactional
    public int revokeSession(UUID actorId, UUID targetId, UUID sessionId, String reason, ClientRequestMetadata metadata) {
        scoped(actorId, targetId);
        return sessions.revokeSession(targetId, sessionId, "Administrator session revocation: " + reason, metadata);
    }

    @Override
    @Transactional
    public int revokeAllSessions(UUID actorId, UUID targetId, String reason, ClientRequestMetadata metadata) {
        scoped(actorId, targetId);
        int count = (int) sessions.activeSessionCount(targetId);
        sessions.revokeAllForUser(targetId, "Administrator revoked all sessions: " + reason, metadata);
        return count;
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<LoginAttemptResponse> loginHistory(UUID actorId, UUID targetId, int page, int size) {
        scoped(actorId, targetId);
        return com.tattvamedha.moms.common.api.PageResponse.of(logins.findByUserAccountId(targetId, com.tattvamedha.moms.common.api.PageRequests.bounded(page, size, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "attemptedAt"))), item -> new LoginAttemptResponse(
                        item.getId(), item.getLoginMethod(), item.isSuccessful(),
                        item.getFailureReason(), item.getIpAddress(), item.getAttemptedAt(),
                        item.getCorrelationId()));
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<SecurityEventResponse> securityEvents(UUID actorId, UUID targetId, int page, int size) {
        scoped(actorId, targetId);
        return com.tattvamedha.moms.common.api.PageResponse.of(securityEvents.findByUserAccountId(targetId, com.tattvamedha.moms.common.api.PageRequests.bounded(page, size, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "occurredAt"))), item -> new SecurityEventResponse(
                        item.getId(), item.getEventType(), item.getSeverity(),
                        item.getDescription(), item.getIpAddress(), item.getOccurredAt(),
                        item.getCorrelationId()));
    }

    @Override
    @Transactional
    public UserResponse updateUser(UUID actorId, UUID targetId, AdminUpdateUserRequest request,
                                   ClientRequestMetadata metadata) {
        UserAccount target = scoped(actorId, targetId);
        guardPrime(actorId, target, "edited");
        if (target.getAccountStatus() == AccountStatus.ARCHIVED) {
            throw new InvalidRequestException("Archived accounts cannot be edited. Restore the account first");
        }
        List<String> changes = new java.util.ArrayList<>();
        if (request.username() != null && !request.username().isBlank()) {
            String normalized = IdentityNormalizer.username(request.username());
            if (!normalized.equals(target.getNormalizedUsername())) {
                if (users.existsByNormalizedUsername(normalized)) {
                    throw new ConflictException("Username already exists");
                }
                target.setUsername(request.username().trim());
                target.setNormalizedUsername(normalized);
                changes.add("username");
            }
        }
        if (request.displayName() != null && !request.displayName().isBlank()
                && !request.displayName().trim().equals(target.getDisplayName())) {
            target.setDisplayName(request.displayName().trim());
            changes.add("displayName");
        }
        if (request.primaryDepartmentId() != null
                && !request.primaryDepartmentId().equals(target.getPrimaryDepartmentId())) {
            target.setPrimaryDepartmentId(request.primaryDepartmentId());
            changes.add("primaryDepartmentId");
        }
        if (request.webAccessEnabled() != null && request.webAccessEnabled() != target.isWebAccessEnabled()) {
            target.setWebAccessEnabled(request.webAccessEnabled());
            changes.add("webAccessEnabled=" + request.webAccessEnabled());
        }
        if (request.mobileAccessEnabled() != null && request.mobileAccessEnabled() != target.isMobileAccessEnabled()) {
            target.setMobileAccessEnabled(request.mobileAccessEnabled());
            changes.add("mobileAccessEnabled=" + request.mobileAccessEnabled());
        }
        if (request.otpLoginEnabled() != null && request.otpLoginEnabled() != target.isOtpLoginEnabled()) {
            target.setOtpLoginEnabled(request.otpLoginEnabled());
            changes.add("otpLoginEnabled=" + request.otpLoginEnabled());
        }
        if (request.passwordLoginEnabled() != null
                && request.passwordLoginEnabled() != target.isPasswordLoginEnabled()) {
            if (request.passwordLoginEnabled() && !passwords.isConfigured(target)) {
                throw new InvalidRequestException(
                        "Password sign-in cannot be enabled before a password is set. Use Set password");
            }
            target.setPasswordLoginEnabled(request.passwordLoginEnabled());
            changes.add("passwordLoginEnabled=" + request.passwordLoginEnabled());
        }
        if (!target.isOtpLoginEnabled() && !target.isPasswordLoginEnabled()
                && target.getAccountStatus() == AccountStatus.ACTIVE) {
            throw new InvalidRequestException("At least one sign-in method (OTP or password) must stay enabled");
        }
        if (changes.isEmpty()) {
            return mapper.toResponse(target);
        }
        target.setUpdatedBy(actorId);
        users.save(target);
        events.record(targetId, SecurityEventType.USER_UPDATED, SecurityEventSeverity.INFO,
                "Administrator " + actorId + " updated " + String.join(", ", changes)
                        + ". Reason: " + request.reason(), metadata);
        return mapper.toResponse(target);
    }

    @Override
    @Transactional
    public UserResponse archiveUser(UUID actorId, UUID targetId, String reason, ClientRequestMetadata metadata) {
        requireReason(reason);
        UserAccount target = scoped(actorId, targetId);
        if (actorId.equals(targetId)) {
            throw new AccessPolicyViolationException("You cannot delete your own account");
        }
        if (target.isPrimeSuperAdmin()) {
            throw new AccessPolicyViolationException("The prime super administrator cannot be deleted");
        }
        if (target.getAccountStatus() == AccountStatus.ARCHIVED) {
            return mapper.toResponse(target);
        }
        AccountStatus previous = target.getAccountStatus();
        target.setAccountStatus(AccountStatus.ARCHIVED);
        target.setOtpLoginEnabled(false);
        target.setPasswordLoginEnabled(false);
        target.setLockedUntil(null);
        target.setUpdatedBy(actorId);
        users.save(target);
        passwords.revokeCredential(target, actorId);
        sessions.revokeAllForUser(targetId, "Account deleted by administrator", metadata);
        events.record(targetId, SecurityEventType.USER_ARCHIVED, SecurityEventSeverity.WARNING,
                "Administrator " + actorId + " deleted (archived) the account, previous status "
                        + previous + ". Reason: " + reason, metadata);
        return mapper.toResponse(target);
    }

    @Override
    @Transactional
    public UserResponse setPassword(UUID actorId, UUID targetId, AdminSetPasswordRequest request,
                                    ClientRequestMetadata metadata) {
        UserAccount target = scoped(actorId, targetId);
        guardPasswordTarget(actorId, target);
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new InvalidRequestException("Password and confirmation do not match");
        }
        passwords.adminSetPassword(target, request.newPassword(), actorId, request.changeRequired());
        target.setPasswordLoginEnabled(true);
        if (target.isFirstLoginSetupRequired()
                || target.getAccountStatus() == AccountStatus.FIRST_LOGIN_SETUP_REQUIRED
                || target.getAccountStatus() == AccountStatus.PENDING_ACTIVATION
                || target.getAccountStatus() == AccountStatus.LOCKED) {
            target.setFirstLoginSetupRequired(false);
            target.setAccountStatus(AccountStatus.ACTIVE);
        }
        target.setFailedLoginCount(0);
        target.setLockedUntil(null);
        target.setUpdatedBy(actorId);
        users.save(target);
        if (request.signOutEverywhere()) {
            sessions.revokeAllForUser(targetId, "Password set by administrator", metadata);
        }
        events.record(targetId, SecurityEventType.PASSWORD_ADMIN_SET, SecurityEventSeverity.WARNING,
                "Administrator " + actorId + " set a new password (change at next sign-in="
                        + request.changeRequired() + "). Reason: " + request.reason(), metadata);
        return mapper.toResponse(target);
    }

    @Override
    @Transactional
    public UserResponse resetPassword(UUID actorId, UUID targetId, String reason, ClientRequestMetadata metadata) {
        requireReason(reason);
        UserAccount target = scoped(actorId, targetId);
        guardPasswordTarget(actorId, target);
        passwords.revokeCredential(target, actorId);
        boolean privileged = target.getUserType() == UserType.STAFF
                || target.getUserType() == UserType.PLATFORM_ADMIN;
        if (privileged) {
            // Next sign-in: OTP to a verified contact, then choose a new password.
            target.setPasswordLoginEnabled(false);
            target.setOtpLoginEnabled(true);
            target.setFirstLoginSetupRequired(true);
            target.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        } else if (target.getAccountStatus() == AccountStatus.LOCKED) {
            target.setAccountStatus(AccountStatus.ACTIVE);
        }
        target.setFailedLoginCount(0);
        target.setLockedUntil(null);
        target.setUpdatedBy(actorId);
        users.save(target);
        sessions.revokeAllForUser(targetId, "Password reset by administrator", metadata);
        events.record(targetId, SecurityEventType.PASSWORD_ADMIN_RESET, SecurityEventSeverity.WARNING,
                "Administrator " + actorId + " reset the password ("
                        + (privileged ? "OTP + new password at next sign-in" : "user must use forgot password")
                        + "). Reason: " + reason, metadata);
        return mapper.toResponse(target);
    }

    private void guardPrime(UUID actorId, UserAccount target, String action) {
        if (target.isPrimeSuperAdmin() && !actorId.equals(target.getId())) {
            throw new AccessPolicyViolationException("Only the prime super administrator can be " + action + " by themselves");
        }
    }

    private void guardPasswordTarget(UUID actorId, UserAccount target) {
        if (actorId.equals(target.getId())) {
            throw new AccessPolicyViolationException("Use My profile > Change password for your own account");
        }
        if (target.isPrimeSuperAdmin()) {
            throw new AccessPolicyViolationException(
                    "The prime super administrator password can only be changed by the prime administrator");
        }
        if (target.getAccountStatus() == AccountStatus.ARCHIVED) {
            throw new InvalidRequestException("Archived accounts cannot sign in. Restore the account first");
        }
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new InvalidRequestException("A reason is required");
        }
    }

    protected UserResponse status(
            UUID actorId,
            UUID targetId,
            AdminUserActionRequest request,
            AccountStatus targetStatus,
            SecurityEventType type,
            ClientRequestMetadata metadata) {
        UserAccount target = scoped(actorId, targetId);
        if (target.isPrimeSuperAdmin()) {
            throw new AccessPolicyViolationException(
                    "Prime super administrator cannot be blocked, suspended or reactivated through scoped operations");
        }
        AccountStatus previous = target.getAccountStatus();
        if (previous == AccountStatus.ARCHIVED && type != SecurityEventType.USER_REACTIVATED) {
            throw new InvalidRequestException("Archived accounts can only be restored with Reactivate");
        }
        if (previous == AccountStatus.ARCHIVED) {
            // Restore a deleted account. Its password was revoked on delete, so staff set a
            // new one after an OTP at next sign-in; consumers use forgot password.
            boolean privileged = target.getUserType() == UserType.STAFF
                    || target.getUserType() == UserType.PLATFORM_ADMIN;
            target.setOtpLoginEnabled(true);
            target.setPasswordLoginEnabled(!privileged && passwords.isConfigured(target));
            target.setFirstLoginSetupRequired(privileged);
            targetStatus = privileged ? AccountStatus.FIRST_LOGIN_SETUP_REQUIRED : AccountStatus.ACTIVE;
        }
        target.setAccountStatus(targetStatus);
        target.setUpdatedBy(actorId);
        if (targetStatus == AccountStatus.ACTIVE) {
            target.setFailedLoginCount(0);
            target.setLockedUntil(null);
        }
        users.save(target);
        if (request.revokeAllSessions()
                || targetStatus == AccountStatus.BLOCKED
                || targetStatus == AccountStatus.SUSPENDED) {
            sessions.revokeAllForUser(targetId, "Account status changed to " + targetStatus, metadata);
        }
        events.record(
                targetId,
                type,
                SecurityEventSeverity.WARNING,
                "Administrator " + actorId + " changed status from " + previous + " to "
                        + targetStatus + ". Reason: " + request.reason(),
                metadata);
        return mapper.toResponse(target);
    }

    private UserAccount scoped(UUID actorId, UUID targetId) {
        UserAccount actor = user(actorId);
        UserAccount target = user(targetId);
        if (isPlatformScope(actor)) {
            return target;
        }
        if (target.isPrimeSuperAdmin()) {
            throw new AccessPolicyViolationException(
                    "Scoped administrators cannot manage the prime super administrator");
        }
        if (actor.getOrganizationId() == null
                || !Objects.equals(actor.getOrganizationId(), target.getOrganizationId())) {
            throw new AccessPolicyViolationException(
                    "Target user is outside the administrator tenant scope");
        }
        if (actor.getPrimaryHospitalId() != null
                && !Objects.equals(actor.getPrimaryHospitalId(), target.getPrimaryHospitalId())) {
            throw new AccessPolicyViolationException(
                    "Target user is outside the administrator hospital scope");
        }
        return target;
    }

    private boolean isPlatformScope(UserAccount actor) {
        return actor.isPrimeSuperAdmin() || actor.getUserType() == UserType.PLATFORM_ADMIN;
    }

    private UserAccount user(UUID id) {
        return users.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
