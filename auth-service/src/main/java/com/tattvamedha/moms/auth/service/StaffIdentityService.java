package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.response.StaffIdentityResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface StaffIdentityService {
    StaffIdentityResponse get(UUID staffId);
    StaffIdentityResponse updateDisplayName(UUID staffId, String displayName, ClientRequestMetadata metadata);
}
