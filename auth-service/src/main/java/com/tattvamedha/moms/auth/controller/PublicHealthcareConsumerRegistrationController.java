package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.dto.request.CompleteConsumerRegistrationRequest;
import com.tattvamedha.moms.auth.dto.request.ConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.request.VerifyConsumerRegistrationOtpRequest;
import com.tattvamedha.moms.auth.dto.response.ConsumerRegistrationResponse;
import com.tattvamedha.moms.auth.dto.response.OtpChallengeResponse;
import com.tattvamedha.moms.auth.dto.response.RegistrationOtpVerifiedResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadataResolver;
import com.tattvamedha.moms.auth.service.HealthcareConsumerRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public self-registration API exclusively for healthcare-user consumers.
 */
@RestController
@RequestMapping("/api/v1/public/healthcare-consumers/registration")
public class PublicHealthcareConsumerRegistrationController {
    private static final Logger log = LoggerFactory.getLogger(
            PublicHealthcareConsumerRegistrationController.class);
    private final HealthcareConsumerRegistrationService service;
    private final ClientRequestMetadataResolver metadataResolver;

    public PublicHealthcareConsumerRegistrationController(
            HealthcareConsumerRegistrationService service,
            ClientRequestMetadataResolver metadataResolver) {
        this.service = service;
        this.metadataResolver = metadataResolver;
    }

    @PostMapping("/otp/request")
    public ResponseEntity<OtpChallengeResponse> requestOtp(
            @Valid @RequestBody ConsumerRegistrationOtpRequest request,
            HttpServletRequest servletRequest) {
        log.info("Healthcare consumer registration OTP request channel={}", request.channel());
        return ResponseEntity.accepted().body(
                service.requestOtp(request, metadataResolver.resolve(servletRequest)));
    }

    @PostMapping("/otp/verify")
    public RegistrationOtpVerifiedResponse verifyOtp(
            @Valid @RequestBody VerifyConsumerRegistrationOtpRequest request,
            HttpServletRequest servletRequest) {
        log.info("Healthcare consumer registration OTP verification challengeId={}", request.challengeId());
        return service.verifyOtp(request, metadataResolver.resolve(servletRequest));
    }

    @PostMapping("/complete")
    public ResponseEntity<ConsumerRegistrationResponse> complete(
            @Valid @RequestBody CompleteConsumerRegistrationRequest request,
            HttpServletRequest servletRequest) {
        ConsumerRegistrationResponse response = service.complete(
                request, metadataResolver.resolve(servletRequest));
        log.info("Healthcare consumer registration completed userId={}", response.userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
