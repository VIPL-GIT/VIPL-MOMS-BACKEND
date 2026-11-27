package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.ContactChangeResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface ContactChangeService {
    ContactChangeResponse requestSelf(UUID userId, RequestSelfContactChangeRequest request, ClientRequestMetadata metadata);
    ContactChangeResponse verifyOld(UUID userId, VerifyContactChangeOtpRequest request, ClientRequestMetadata metadata);
    ContactChangeResponse verifyNew(UUID userId, VerifyContactChangeOtpRequest request, UUID currentSessionId, ClientRequestMetadata metadata);
    ContactChangeResponse requestAdmin(UUID actorId, UUID targetUserId, AdminContactChangeRequest request, ClientRequestMetadata metadata);
    ContactChangeResponse verifyAdmin(UUID actorId, UUID targetUserId, VerifyContactChangeOtpRequest request, ClientRequestMetadata metadata);
    ContactChangeResponse emergencyOverride(UUID actorId, UUID targetUserId, EmergencyContactOverrideRequest request, ClientRequestMetadata metadata);
}
