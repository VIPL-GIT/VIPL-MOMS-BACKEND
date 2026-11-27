package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.request.ReplaceStaffAuthoritiesRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAuthorityGrantRequest;
import com.tattvamedha.moms.auth.dto.response.StaffAuthorityGrantResponse;
import com.tattvamedha.moms.auth.entity.StaffAuthorityGrant;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.exception.StaffProvisioningValidationException;
import com.tattvamedha.moms.auth.repository.StaffAuthorityGrantRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.StaffAuthorityGrantService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffAuthorityGrantServiceImpl implements StaffAuthorityGrantService {

    private static final Logger log = LoggerFactory.getLogger(StaffAuthorityGrantServiceImpl.class);
    private static final Pattern AUTHORITY_PATTERN = Pattern.compile("[a-z0-9][a-z0-9._:-]{1,159}");

    private final UserAccountRepository users;
    private final StaffAuthorityGrantRepository grants;
    private final TokenSessionService sessions;
    private final SecurityEventService events;

    public StaffAuthorityGrantServiceImpl(
            UserAccountRepository users,
            StaffAuthorityGrantRepository grants,
            TokenSessionService sessions,
            SecurityEventService events) {
        this.users = users;
        this.grants = grants;
        this.sessions = sessions;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StaffAuthorityGrantResponse> list(UUID staffId) {
        UserAccount user = requireAdministrationManagedStaff(staffId);
        return grants.findAllByUserAccountIdOrderByAuthorityCodeAsc(user.getId()).stream()
                .map(grant -> response(user, grant))
                .toList();
    }

    @Override
    @Transactional
    public StaffAuthorityGrantResponse create(
            UUID staffId,
            StaffAuthorityGrantRequest request,
            ClientRequestMetadata metadata) {
        UserAccount user = requireAdministrationManagedStaff(staffId);
        String authority = normalize(request.authorityCode());
        if (grants.existsByUserAccountIdAndAuthorityCode(user.getId(), authority)) {
            throw new ConflictException("Authority is already assigned to this staff account");
        }
        StaffAuthorityGrant grant = new StaffAuthorityGrant();
        grant.setUserAccountId(user.getId());
        grant.setAuthorityCode(authority);
        grant = grants.saveAndFlush(grant);
        accessChanged(user, SecurityEventType.STAFF_AUTHORITY_GRANTED,
                "Staff authority granted: " + authority, metadata);
        log.info("Staff authority created staffId={} authUserId={} authority={}", staffId, user.getId(), authority);
        return response(user, grant);
    }

    @Override
    @Transactional
    public StaffAuthorityGrantResponse update(
            UUID staffId,
            UUID grantId,
            StaffAuthorityGrantRequest request,
            ClientRequestMetadata metadata) {
        UserAccount user = requireAdministrationManagedStaff(staffId);
        StaffAuthorityGrant grant = grants.findByIdAndUserAccountId(grantId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Staff authority grant not found"));
        String authority = normalize(request.authorityCode());
        if (authority.equals(grant.getAuthorityCode())) {
            return response(user, grant);
        }
        if (grants.existsByUserAccountIdAndAuthorityCode(user.getId(), authority)) {
            throw new ConflictException("Authority is already assigned to this staff account");
        }
        String previous = grant.getAuthorityCode();
        grant.setAuthorityCode(authority);
        grant = grants.saveAndFlush(grant);
        accessChanged(user, SecurityEventType.STAFF_AUTHORITY_UPDATED,
                "Staff authority changed from " + previous + " to " + authority, metadata);
        log.info("Staff authority updated staffId={} authUserId={} grantId={} authority={}", staffId, user.getId(), grantId, authority);
        return response(user, grant);
    }

    @Override
    @Transactional
    public void delete(UUID staffId, UUID grantId, ClientRequestMetadata metadata) {
        UserAccount user = requireAdministrationManagedStaff(staffId);
        StaffAuthorityGrant grant = grants.findByIdAndUserAccountId(grantId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Staff authority grant not found"));
        String authority = grant.getAuthorityCode();
        grants.delete(grant);
        grants.flush();
        accessChanged(user, SecurityEventType.STAFF_AUTHORITY_REVOKED,
                "Staff authority revoked: " + authority, metadata);
        log.warn("Staff authority deleted staffId={} authUserId={} grantId={} authority={}", staffId, user.getId(), grantId, authority);
    }

    @Override
    @Transactional
    public List<StaffAuthorityGrantResponse> replace(
            UUID staffId,
            ReplaceStaffAuthoritiesRequest request,
            ClientRequestMetadata metadata) {
        UserAccount user = requireAdministrationManagedStaff(staffId);
        Set<String> desired = normalizeAll(request.authorities());
        List<StaffAuthorityGrant> existing = grants.findAllByUserAccountId(user.getId());
        Set<String> current = existing.stream()
                .map(StaffAuthorityGrant::getAuthorityCode)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        if (current.equals(desired)) {
            return grants.findAllByUserAccountIdOrderByAuthorityCodeAsc(user.getId()).stream()
                    .map(grant -> response(user, grant))
                    .toList();
        }

        Map<String, StaffAuthorityGrant> retained = new LinkedHashMap<>();
        List<StaffAuthorityGrant> remove = new ArrayList<>();
        for (StaffAuthorityGrant grant : existing) {
            String code = normalize(grant.getAuthorityCode());
            if (!desired.contains(code) || retained.containsKey(code)) {
                remove.add(grant);
            } else {
                retained.put(code, grant);
            }
        }
        if (!remove.isEmpty()) {
            grants.deleteAllInBatch(remove);
        }
        List<StaffAuthorityGrant> add = new ArrayList<>();
        for (String code : desired) {
            if (retained.containsKey(code)) continue;
            StaffAuthorityGrant grant = new StaffAuthorityGrant();
            grant.setUserAccountId(user.getId());
            grant.setAuthorityCode(code);
            add.add(grant);
        }
        if (!add.isEmpty()) grants.saveAll(add);
        grants.flush();

        accessChanged(user, SecurityEventType.STAFF_AUTHORITIES_REPLACED,
                "Administration replaced staff authorities; old=" + current.size() + ", new=" + desired.size(), metadata);
        log.warn("Staff authorities replaced staffId={} authUserId={} oldCount={} newCount={}", staffId, user.getId(), current.size(), desired.size());
        return grants.findAllByUserAccountIdOrderByAuthorityCodeAsc(user.getId()).stream()
                .map(grant -> response(user, grant))
                .toList();
    }

    private UserAccount requireAdministrationManagedStaff(UUID staffId) {
        UserAccount user = users.findByStaffId(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff authentication account not found"));
        if (user.isPrimeSuperAdmin() || user.getUserType() != UserType.STAFF || !user.isAdministrationManaged()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_AUTHORITY_TARGET_INVALID",
                    "Only Administration-managed staff identities can receive staff module authorities",
                    "staffId");
        }
        return user;
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_AUTHORITY_REQUIRED", "Authority code is required", "authorityCode");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!AUTHORITY_PATTERN.matcher(normalized).matches()) {
            throw new StaffProvisioningValidationException(
                    "STAFF_AUTHORITY_CODE_INVALID", "Invalid staff authority code: " + value, "authorityCode");
        }
        if (normalized.startsWith("auth.")
                || normalized.startsWith("platform.")
                || normalized.startsWith("tenant.")
                || normalized.startsWith("session.admin.")
                || normalized.startsWith("hospital.internal.")) {
            throw new StaffProvisioningValidationException(
                    "STAFF_AUTHORITY_NOT_GRANTABLE",
                    "Control-plane authority cannot be assigned as staff module access: " + value,
                    "authorityCode");
        }
        return normalized;
    }

    private Set<String> normalizeAll(List<String> values) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (values == null) return result;
        for (String value : values) result.add(normalize(value));
        return result;
    }

    private void accessChanged(
            UserAccount user,
            SecurityEventType type,
            String description,
            ClientRequestMetadata metadata) {
        sessions.revokeAllForUser(
                user.getId(),
                "Administration changed staff module access; sign-in is required to load the new authorities",
                metadata);
        events.record(user.getId(), type, SecurityEventSeverity.WARNING, description, metadata);
    }

    private StaffAuthorityGrantResponse response(UserAccount user, StaffAuthorityGrant grant) {
        return new StaffAuthorityGrantResponse(
                grant.getId(), user.getId(), user.getStaffId(), grant.getAuthorityCode(),
                grant.getCreatedAt(), grant.getUpdatedAt());
    }
}
