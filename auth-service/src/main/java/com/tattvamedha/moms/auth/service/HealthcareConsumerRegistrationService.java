package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.CompleteConsumerRegistrationRequest;
import com.tattvamedha.moms.auth.dto.request.ConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ConsumerRegistrationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.dto.response.RegistrationOtpVerifiedResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;

public interface HealthcareConsumerRegistrationService {
    OtpChallengeResponse requestOtp(ConsumerRegistrationOtpRequest request, ClientRequestMetadata metadata);
    RegistrationOtpVerifiedResponse verifyOtp(
            VerifyConsumerRegistrationOtpRequest request, ClientRequestMetadata metadata);
    ConsumerRegistrationResponse complete(
            CompleteConsumerRegistrationRequest request, ClientRequestMetadata metadata);
}
