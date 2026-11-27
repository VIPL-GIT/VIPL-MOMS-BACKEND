package com.tattvamedha.moms.auth.mapper;

import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Maps UserAccount entities to safe response DTOs. */
@Component
public class UserMapper {
    private static final Logger log = LoggerFactory.getLogger(UserMapper.class);

    public UserResponse toResponse(UserAccount entity) {
        log.debug("Mapping user response userId={}", entity.getId());
        return new UserResponse(
                entity.getId(), entity.getPersonId(), entity.getStaffId(),
                entity.getUsername(), entity.getDisplayName(),
                entity.getEmail(), entity.getMobileNumber(), entity.getProfileImageUrl(),
                entity.getProfileImageUpdatedAt(), entity.getUserType(), entity.getAccountStatus(),
                entity.getOrganizationId(), entity.getPrimaryHospitalId(),
                entity.getPrimaryDepartmentId(), entity.isWebAccessEnabled(),
                entity.isMobileAccessEnabled(), entity.isAdministrationManaged(),
                entity.isOtpLoginEnabled(), entity.isPasswordLoginEnabled(),
                entity.isFirstLoginSetupRequired(), entity.isEmailVerified(), entity.isMobileVerified(),
                entity.isPrimeSuperAdmin(), entity.getEmailVerifiedAt(), entity.getMobileVerifiedAt(),
                entity.getRegisteredAt(), entity.getLastLoginAt());
    }
}
