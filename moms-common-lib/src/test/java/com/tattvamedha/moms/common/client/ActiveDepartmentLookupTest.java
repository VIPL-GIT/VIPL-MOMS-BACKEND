package com.tattvamedha.moms.common.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** New department references are only allowed to an existing, ACTIVE department of the caller's own hospital. */
class ActiveDepartmentLookupTest {

    final InternalServiceClient client = mock(InternalServiceClient.class);
    final ReferenceDataClient refs = new ReferenceDataClient(client);
    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();
    final Scope scope = new Scope(tenant, hospital, null);
    final UUID id = UUID.randomUUID();

    private void answer(DepartmentRef ref) {
        when(client.getOptional(eq("department-service"), eq("/internal/departments/" + id), any(), any(), any()))
                .thenReturn(Optional.ofNullable(ref));
    }

    @Test
    void activeDepartmentOfTheSameHospitalIsAccepted() {
        answer(new DepartmentRef(id, tenant, hospital, "CARD", "Cardiology", "ACTIVE"));
        assertThat(refs.activeDepartment(scope, id).name()).isEqualTo("Cardiology");
    }

    @Test
    void noDepartmentMeansNoLookup() {
        assertThat(refs.activeDepartment(scope, null)).isNull();
        verifyNoInteractions(client);
    }

    @Test
    void inactiveDepartmentIsRejectedWithAClearMessage() {
        answer(new DepartmentRef(id, tenant, hospital, "CARD", "Cardiology", "INACTIVE"));
        assertThatThrownBy(() -> refs.activeDepartment(scope, id)).isInstanceOf(BusinessRuleException.class)
                .hasMessage("Cardiology is inactive. Choose an active department.")
                .extracting(e -> ((MomsException) e).getCode()).isEqualTo("DEPARTMENT_NOT_ACTIVE");
    }

    @Test
    void missingOrOtherHospitalDepartmentIsNotFound() {
        answer(null);
        assertThatThrownBy(() -> refs.activeDepartment(scope, id)).isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Department was not found at this hospital.");
        answer(new DepartmentRef(id, tenant, UUID.randomUUID(), "CARD", "Cardiology", "ACTIVE"));
        assertThatThrownBy(() -> refs.activeDepartment(scope, id)).isInstanceOf(ResourceNotFoundException.class);
    }
}
