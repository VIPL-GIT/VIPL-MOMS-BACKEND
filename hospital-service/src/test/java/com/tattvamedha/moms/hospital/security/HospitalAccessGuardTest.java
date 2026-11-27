package com.tattvamedha.moms.hospital.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.exception.ForbiddenOperationException;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HospitalAccessGuardTest {

    private final HospitalAccessGuard guard = new HospitalAccessGuard();

    @Test
    void hospitalAdminCannotReadAnotherBranch() {
        UUID tenantId = UUID.randomUUID();
        UUID ownHospital = UUID.randomUUID();
        CurrentActor actor = new CurrentActor(
                UUID.randomUUID(),
                tenantId,
                ownHospital,
                false,
                Set.of("hospital.read", "hospital.update", "hospital.internal.manage")
        );

        Hospital other = hospital(tenantId, UUID.randomUUID());
        assertThrows(
                ForbiddenOperationException.class,
                () -> guard.requireHospitalRead(actor, other)
        );
    }

    @Test
    void hospitalAdminCannotUpdateAnotherBranchEvenWithUpdateAuthority() {
        UUID tenantId = UUID.randomUUID();
        UUID ownHospital = UUID.randomUUID();
        CurrentActor actor = new CurrentActor(
                UUID.randomUUID(),
                tenantId,
                ownHospital,
                false,
                Set.of("hospital.read", "hospital.update")
        );

        Hospital other = hospital(tenantId, UUID.randomUUID());
        assertThrows(
                ForbiddenOperationException.class,
                () -> guard.requireBranchAdministration(actor, other)
        );
    }

    @Test
    void tenantAdminCanAdministerBranchInsideOwnTenant() {
        UUID tenantId = UUID.randomUUID();
        Hospital hospital = hospital(tenantId, UUID.randomUUID());
        CurrentActor actor = new CurrentActor(
                UUID.randomUUID(),
                tenantId,
                null,
                false,
                Set.of("hospital.read", "hospital.update", "hospital.internal.manage")
        );

        assertDoesNotThrow(() -> guard.requireBranchAdministration(actor, hospital));
    }

    @Test
    void primeAdminCanReadHospitalWithoutOrganizationClaim() {
        Hospital hospital = hospital(UUID.randomUUID(), UUID.randomUUID());
        CurrentActor actor = new CurrentActor(
                UUID.randomUUID(),
                null,
                null,
                true,
                Set.of("hospital.read")
        );

        assertDoesNotThrow(() -> guard.requireHospitalRead(actor, hospital));
    }

    private Hospital hospital(UUID tenantId, UUID hospitalId) {
        Hospital hospital = new Hospital();
        hospital.setId(hospitalId);
        hospital.setTenantId(tenantId);
        return hospital;
    }
}
