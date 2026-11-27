package com.tattvamedha.moms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.auth.dto.response.MyRolesResponse;
import org.junit.jupiter.api.Test;

/** Phase 14: a lab technician's headline role was the basic STAFF role because STAFF has more permissions. */
class MyRolesRankTest {

    private static MyRolesResponse.Role role(String code, int permissions) {
        return new MyRolesResponse.Role(code, code, null, "HOSPITAL", true, permissions, null, null, null, null);
    }

    @Test
    void jobRoleOutranksBaselineStaffRoleEvenWithFewerPermissions() {
        assertThat(MyRolesService.rank(role("LAB_TECHNICIAN", 4)))
                .isGreaterThan(MyRolesService.rank(role("STAFF", 7)));
    }

    @Test
    void administratorRolesStillRankAboveJobRoles() {
        assertThat(MyRolesService.rank(role("HOSPITAL_ADMIN", 1)))
                .isGreaterThan(MyRolesService.rank(role("DOCTOR", 26)));
    }
}
