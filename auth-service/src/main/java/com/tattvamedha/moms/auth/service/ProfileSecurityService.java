package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.ChangePasswordRequest;
import com.tattvamedha.moms.auth.dto.response.SecurityMaintenanceResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface ProfileSecurityService {
    int changePassword(UUID userId, UUID currentSessionId,
            ChangePasswordRequest request, ClientRequestMetadata metadata);
    SecurityMaintenanceResponse maintenanceStatus(UUID userId);
}
