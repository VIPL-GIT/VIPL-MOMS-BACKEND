package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.FirstLoginSetupRequest;
import com.tattvamedha.moms.auth.dto.response.TokenResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;

public interface FirstLoginSetupService {
    TokenResponse complete(FirstLoginSetupRequest request, ClientRequestMetadata metadata);
}
