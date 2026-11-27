package com.tattvamedha.moms.auth.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PublicAuthenticationPathsTest {

    @Test
    void firstLoginEndpointsArePublicAuthenticationPaths() {
        assertTrue(PublicAuthenticationPaths.isPublic(
                "/api/v1/auth/first-login/setup"));
        assertTrue(PublicAuthenticationPaths.isPublic(
                "/api/v1/auth/otp/verify"));
    }

    @Test
    void removedFaceAndPasskeyEndpointsAreNotPublic() {
        assertFalse(PublicAuthenticationPaths.isPublic("/api/v1/auth/face/verify"));
        assertFalse(PublicAuthenticationPaths.isPublic("/api/v1/auth/passkey/login/verify"));
        assertFalse(PublicAuthenticationPaths.isPublic("/api/v1/auth/first-login/passkey/setup"));
    }

    @Test
    void protectedProfileAndLogoutEndpointsRemainSessionProtected() {
        assertFalse(PublicAuthenticationPaths.isPublic("/api/v1/profile/me"));
        assertFalse(PublicAuthenticationPaths.isPublic("/api/v1/auth/logout"));
    }
    @Test
    void administrationStaffProvisioningIsNotAConsumerPublicAuthenticationPath() {
        assertFalse(PublicAuthenticationPaths.isPublic(
                "/api/v1/admin/staff-access/provision"));
    }

}

