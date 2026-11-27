package com.tattvamedha.moms.hospital.integration.department;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.client.DepartmentDirectoryClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.hospital.exception.InvalidRequestException;
import com.tattvamedha.moms.hospital.exception.ServiceUnavailableException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Rooms and service locations may only point at an existing, ACTIVE department of the same hospital. */
class DepartmentGuardTest {

    final DepartmentDirectoryClient directory = mock(DepartmentDirectoryClient.class);
    final DepartmentGuard guard = new DepartmentGuard(directory);
    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();
    final UUID id = UUID.randomUUID();

    @Test
    void acceptsActiveDepartmentOfTheSameHospital() {
        when(directory.find(any(), any(), any())).thenReturn(Optional.of(new DepartmentRef(id, tenant, hospital, "RAD", "Radiology", "ACTIVE")));
        assertThat(guard.requireActive(tenant, hospital, id).name()).isEqualTo("Radiology");
    }

    @Test
    void noDepartmentNoLookup() {
        assertThat(guard.requireActive(tenant, hospital, null)).isNull();
        verifyNoInteractions(directory);
    }

    @Test
    void rejectsInactiveMissingAndOtherHospitalDepartments() {
        when(directory.find(any(), any(), any())).thenReturn(Optional.of(new DepartmentRef(id, tenant, hospital, "RAD", "Radiology", "INACTIVE")));
        assertThatThrownBy(() -> guard.requireActive(tenant, hospital, id)).isInstanceOf(InvalidRequestException.class)
                .hasMessage("Radiology is inactive. Choose an active department.");
        when(directory.find(any(), any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> guard.requireActive(tenant, hospital, id)).isInstanceOf(InvalidRequestException.class)
                .hasMessage("Department was not found at this hospital.");
        when(directory.find(any(), any(), any())).thenReturn(Optional.of(new DepartmentRef(id, tenant, UUID.randomUUID(), "RAD", "Radiology", "ACTIVE")));
        assertThatThrownBy(() -> guard.requireActive(tenant, hospital, id)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void failsClosedWhenDepartmentServiceCannotAnswer() {
        when(directory.find(any(), any(), any())).thenThrow(new DepartmentDirectoryClient.DirectoryUnavailableException("down"));
        assertThatThrownBy(() -> guard.requireActive(tenant, hospital, id)).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("The department could not be confirmed right now. Please try again shortly.");
    }
}
