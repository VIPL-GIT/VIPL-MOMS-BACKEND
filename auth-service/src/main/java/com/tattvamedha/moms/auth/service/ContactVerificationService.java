package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.RequestContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyContactVerificationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ContactVerificationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface ContactVerificationService {
    OtpChallengeResponse request(
            UUID userId,
            RequestContactVerificationOtpRequest request,
            ClientRequestMetadata metadata);
    ContactVerificationResponse verify(
            UUID userId,
            VerifyContactVerificationOtpRequest request,
            ClientRequestMetadata metadata);
}
