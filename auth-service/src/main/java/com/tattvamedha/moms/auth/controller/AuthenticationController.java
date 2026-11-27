package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.security.ClientRequestMetadataResolver;
import com.tattvamedha.moms.auth.service.AuthenticationService;
import com.tattvamedha.moms.auth.service.FirstLoginSetupService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {
    private static final Logger log = LoggerFactory.getLogger(AuthenticationController.class);
    private final AuthenticationService service;
    private final FirstLoginSetupService firstLoginSetupService;
    private final ClientRequestMetadataResolver metadataResolver;

    public AuthenticationController(
            AuthenticationService service,
            FirstLoginSetupService firstLoginSetupService,
            ClientRequestMetadataResolver metadataResolver) {
        this.service = service;
        this.firstLoginSetupService = firstLoginSetupService;
        this.metadataResolver = metadataResolver;
    }

    @PostMapping("/otp/request")
    public ResponseEntity<LoginOtpChallengeResponse> requestOtp(
            @Valid @RequestBody RequestOtpRequest request,
            HttpServletRequest servletRequest) {
        log.debug("Login OTP request received channel={}", request.channel());
        return ResponseEntity.accepted().body(
                service.requestOtp(request, metadataResolver.resolve(servletRequest)));
    }

    @PostMapping("/otp/verify")
    public AuthenticationResultResponse verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request,
            HttpServletRequest servletRequest) {
        var metadata = metadataResolver.resolve(servletRequest);
        log.info("OTP verification request challengeId={} correlationId={}",
                request.challengeId(), metadata.correlationId());
        return service.verifyOtp(request, metadata);
    }


    @PostMapping("/first-login/setup")
    public TokenResponse firstLoginSetup(
            @Valid @RequestBody FirstLoginSetupRequest request,
            HttpServletRequest servletRequest) {
        var metadata = metadataResolver.resolve(servletRequest);
        log.info("First-login password setup requested correlationId={}", metadata.correlationId());
        return firstLoginSetupService.complete(request, metadata);
    }

    @PostMapping("/password/login")
    public TokenResponse passwordLogin(
            @Valid @RequestBody PasswordLoginRequest request,
            HttpServletRequest servletRequest) {
        return service.loginWithPassword(request, metadataResolver.resolve(servletRequest));
    }

    @PostMapping("/password-reset/otp/request")
    public ResponseEntity<OtpChallengeResponse> requestPasswordResetOtp(
            @Valid @RequestBody PasswordResetOtpRequest request,
            HttpServletRequest servletRequest) {
        return ResponseEntity.accepted().body(
                service.requestPasswordResetOtp(request, metadataResolver.resolve(servletRequest)));
    }

    @PostMapping("/password-reset/otp/verify")
    public AccountActionTokenResponse verifyPasswordResetOtp(
            @Valid @RequestBody VerifyPasswordResetOtpRequest request,
            HttpServletRequest servletRequest) {
        return service.verifyPasswordResetOtp(request, metadataResolver.resolve(servletRequest));
    }

    @PostMapping("/password-reset/complete")
    public ApiMessageResponse completePasswordReset(
            @Valid @RequestBody CompletePasswordResetRequest request,
            HttpServletRequest servletRequest) {
        service.completePasswordReset(request, metadataResolver.resolve(servletRequest));
        return new ApiMessageResponse("Password reset successfully", Instant.now());
    }

    @PostMapping("/token/refresh")
    public TokenResponse refresh(
            @Valid @RequestBody RefreshTokenRequest request,
            HttpServletRequest servletRequest) {
        return service.refresh(request, metadataResolver.resolve(servletRequest));
    }

    @PostMapping("/logout")
    public ApiMessageResponse logout(
            @Valid @RequestBody LogoutRequest request,
            HttpServletRequest servletRequest) {
        service.logout(request, metadataResolver.resolve(servletRequest));
        return new ApiMessageResponse("Logged out successfully", Instant.now());
    }
}
