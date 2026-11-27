package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.dto.response.StaffIdentityResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.StaffIdentityService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffIdentityServiceImpl implements StaffIdentityService {
    private static final Logger log = LoggerFactory.getLogger(StaffIdentityServiceImpl.class);
    private final UserAccountRepository users;
    private final SecurityEventService events;

    public StaffIdentityServiceImpl(UserAccountRepository users, SecurityEventService events) {
        this.users = users;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public StaffIdentityResponse get(UUID staffId) {
        return response(staff(staffId));
    }

    @Override
    @Transactional
    public StaffIdentityResponse updateDisplayName(UUID staffId, String displayName, ClientRequestMetadata metadata) {
        UserAccount user = staff(staffId);
        String value = displayName == null ? "" : displayName.trim();
        if (value.isBlank()) throw new InvalidRequestException("displayName is required");
        user.setDisplayName(value);
        users.save(user);
        events.record(user.getId(), SecurityEventType.STAFF_IDENTITY_SYNCHRONIZED,
                SecurityEventSeverity.INFO, "Administration synchronized staff display name", metadata);
        log.info("Staff display name synchronized staffId={} authUserId={}", staffId, user.getId());
        return response(user);
    }

    private UserAccount staff(UUID staffId) {
        UserAccount user = users.findByStaffId(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff authentication account not found"));
        if (user.getUserType() != UserType.STAFF || !user.isAdministrationManaged()) {
            throw new InvalidRequestException("Staff identity is not Administration-managed");
        }
        return user;
    }

    private StaffIdentityResponse response(UserAccount user) {
        return new StaffIdentityResponse(user.getStaffId(), user.getId(), user.getDisplayName(),
                user.getEmail(), user.getMobileNumber(), user.isEmailVerified(), user.isMobileVerified());
    }
}
