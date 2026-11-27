package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;

public interface AuthenticationService {
    LoginOtpChallengeResponse requestOtp(RequestOtpRequest request, ClientRequestMetadata metadata);
    AuthenticationResultResponse verifyOtp(VerifyOtpRequest request, ClientRequestMetadata metadata);
    TokenResponse loginWithPassword(PasswordLoginRequest request, ClientRequestMetadata metadata);
    OtpChallengeResponse requestPasswordResetOtp(
            PasswordResetOtpRequest request, ClientRequestMetadata metadata);
    AccountActionTokenResponse verifyPasswordResetOtp(
            VerifyPasswordResetOtpRequest request, ClientRequestMetadata metadata);
    void completePasswordReset(
            CompletePasswordResetRequest request, ClientRequestMetadata metadata);
    TokenResponse refresh(RefreshTokenRequest request, ClientRequestMetadata metadata);
    void logout(LogoutRequest request, ClientRequestMetadata metadata);
}
