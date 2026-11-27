package com.tattvamedha.moms.treatment.client;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Lookups needed for safe prescribing: the medicine master (medicine-service) and the patient's recorded
 * allergies (records-service). Medicine names on a prescription are always taken from the master, never from
 * client input.
 */
@Component
public class ClinicalSafetyClient {

    private final InternalServiceClient client;

    public ClinicalSafetyClient(InternalServiceClient client) {
        this.client = client;
    }

    public MedicineRef medicine(Scope scope, UUID medicineId) {
        MedicineRef m = client.getOptional("medicine-service", "/api/v1/medicines/medicines/" + medicineId,
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<MedicineRef>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("MEDICINE_NOT_FOUND", "Medicine was not found in the formulary."));
        if (!"ACTIVE".equals(m.status())) {
            throw new BusinessRuleException("MEDICINE_INACTIVE", m.name() + " is not available for prescribing.");
        }
        return m;
    }

    /** Throws ExternalServiceException if records-service cannot be reached; the caller decides on override. */
    public AllergyCheckResult allergyCheck(Scope scope, UUID patientId, List<MedicineRef> medicines) {
        var request = new AllergyCheckRequest(patientId, medicines.stream()
                .map(m -> new AllergyCheckMedicine(m.id(), m.name(), m.genericName())).toList());
        ApiResponse<AllergyCheckResult> response = client.post("records-service", "/api/v1/records/internal/allergy-check",
                scope.tenantId(), scope.hospitalId(), null, request,
                new ParameterizedTypeReference<ApiResponse<AllergyCheckResult>>() { });
        return response.data();
    }

    public record MedicineRef(UUID id, String medicineCode, String name, String genericName, String strength,
                              String dosageForm, String status, boolean controlledSubstance, boolean highAlert) {
    }

    public record AllergyCheckRequest(UUID patientId, List<AllergyCheckMedicine> medicines) {
    }

    public record AllergyCheckMedicine(UUID medicineId, String name, String genericName) {
    }

    public record AllergyConflict(UUID medicineId, String medicineName, String allergen, String severity, String reaction) {
    }

    public record AllergyCheckResult(boolean checked, List<AllergyConflict> conflicts) {
    }
}
