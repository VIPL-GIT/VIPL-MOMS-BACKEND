package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.StaffAccessProvisioningRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAccessStateRequest;
import com.tattvamedha.moms.auth.dto.response.StaffAccessProvisioningResponse;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;

public interface StaffAccessProvisioningService {
    StaffAccessProvisioningResponse provision(
            StaffAccessProvisioningRequest request,
            ClientRequestMetadata metadata);

    void suspend(
            StaffAccessStateRequest request,
            ClientRequestMetadata metadata);

    void revoke(
            StaffAccessStateRequest request,
            ClientRequestMetadata metadata);
}
