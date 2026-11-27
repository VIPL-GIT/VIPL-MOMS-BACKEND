package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.util.UUID;

public record ConsumerRegistrationResponse(
        UUID userId,
        String username,
        String displayName,
        UserType userType,
        AccountStatus accountStatus,
        String nextStep) { }
