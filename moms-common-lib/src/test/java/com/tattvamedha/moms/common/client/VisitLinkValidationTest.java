package com.tattvamedha.moms.common.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** An encounter, surgery or order may only reference the same patient's appointment or admission. */
class VisitLinkValidationTest {

    final InternalServiceClient client = mock(InternalServiceClient.class);
    final ReferenceDataClient refs = new ReferenceDataClient(client);
    final Scope scope = new Scope(UUID.randomUUID(), UUID.randomUUID(), mock(CurrentActor.class));
    final UUID patient = UUID.randomUUID();

    void appointment(UUID id, Object body) {
        when(client.getOptional(eq("appointment-service"), eq("/api/v1/appointments/appointments/" + id), any(), any(), any()))
                .thenReturn(body == null ? Optional.empty() : Optional.of(ApiResponse.ok(body)));
    }

    void admission(UUID id, Object body) {
        when(client.getOptional(eq("admission-service"), eq("/api/v1/admissions/admissions/" + id), any(), any(), any()))
                .thenReturn(body == null ? Optional.empty() : Optional.of(ApiResponse.ok(body)));
    }

    @Test
    void appointmentMustBeTheSamePatientsAndOpen() {
        UUID ok = UUID.randomUUID();
        appointment(ok, Map.of("patientId", patient.toString(), "status", "CHECKED_IN"));
        assertThat(refs.appointmentForPatient(scope, ok, patient).status()).isEqualTo("CHECKED_IN");

        UUID other = UUID.randomUUID();
        appointment(other, Map.of("patientId", UUID.randomUUID().toString(), "status", "CHECKED_IN"));
        assertThatThrownBy(() -> refs.appointmentForPatient(scope, other, patient))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("does not belong to the selected patient");

        UUID cancelled = UUID.randomUUID();
        appointment(cancelled, Map.of("patientId", patient.toString(), "status", "CANCELLED"));
        assertThatThrownBy(() -> refs.appointmentForPatient(scope, cancelled, patient)).hasMessageContaining("cancelled");

        UUID missing = UUID.randomUUID();
        appointment(missing, null);
        assertThatThrownBy(() -> refs.appointmentForPatient(scope, missing, patient)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void admissionMustBeTheSamePatientsAndActive() {
        UUID ok = UUID.randomUUID();
        admission(ok, Map.of("admission", Map.of("patientId", patient.toString(), "status", "ADMITTED")));
        assertThat(refs.admissionForPatient(scope, ok, patient).patientId()).isEqualTo(patient);

        UUID other = UUID.randomUUID();
        admission(other, Map.of("admission", Map.of("patientId", UUID.randomUUID().toString(), "status", "ADMITTED")));
        assertThatThrownBy(() -> refs.admissionForPatient(scope, other, patient)).hasMessageContaining("does not belong");

        UUID discharged = UUID.randomUUID();
        admission(discharged, Map.of("admission", Map.of("patientId", patient.toString(), "status", "DISCHARGED")));
        assertThatThrownBy(() -> refs.admissionForPatient(scope, discharged, patient)).hasMessageContaining("discharged");
    }
}
