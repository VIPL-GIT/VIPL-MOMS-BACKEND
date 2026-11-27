package com.tattvamedha.moms.auth.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.auth.dto.response.UserResponse;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserMapperProfileImageTest {
    @Test
    void includesProfileImageMetadataInSafeResponse() {
        Instant updatedAt = Instant.parse("2026-08-06T07:00:00Z");
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setUsername("consumer@example.com");
        user.setNormalizedUsername("consumer@example.com");
        user.setDisplayName("Healthcare Consumer");
        user.setUserType(UserType.HEALTHCARE_USER_CONSUMER);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setProfileImageUrl("/api/v1/profile/images/abc?v=1");
        user.setProfileImageUpdatedAt(updatedAt);

        UserResponse response = new UserMapper().toResponse(user);

        assertThat(response.profileImageUrl())
                .isEqualTo("/api/v1/profile/images/abc?v=1");
        assertThat(response.profileImageUpdatedAt()).isEqualTo(updatedAt);
    }
}
