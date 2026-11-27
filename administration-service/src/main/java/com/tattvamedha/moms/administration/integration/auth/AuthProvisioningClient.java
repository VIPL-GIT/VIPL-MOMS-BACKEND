package com.tattvamedha.moms.administration.integration.auth;

import java.util.List;
import java.util.UUID;

public interface AuthProvisioningClient {
    boolean enabled();
    AuthStaffProvisioningResponse provision(AuthStaffProvisioningRequest request);
    void suspend(UUID staffId, UUID authUserId);
    void revoke(UUID staffId, UUID authUserId);
    void replaceAuthorities(UUID staffId, List<String> authorities);
    AuthStaffIdentityResponse staffIdentity(UUID staffId);
    void updateDisplayName(UUID staffId, String displayName);
}
