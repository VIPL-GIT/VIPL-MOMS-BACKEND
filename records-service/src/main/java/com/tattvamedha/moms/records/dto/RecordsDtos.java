package com.tattvamedha.moms.records.dto;

import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class RecordsDtos {

    private RecordsDtos() {
    }

    public record AllergyCheckMedicine(@NotNull UUID medicineId, @NotBlank String name, String genericName) {
    }

    public record AllergyCheckRequest(@NotNull UUID patientId, @NotEmpty List<@Valid AllergyCheckMedicine> medicines) {
    }

    public record AllergyConflict(UUID medicineId, String medicineName, String allergen, String severity, String reaction) {
    }

    /**
     * {@code method} documents what was checked so prescribers are not over-reassured: direct allergen / medicine
     * matching only; class cross-reactivity requires a licensed drug knowledge base and is not inferred.
     */
    public record AllergyCheckResult(boolean checked, List<AllergyConflict> conflicts, String method) {
    }

    public record PatientSafetySummary(UUID patientId, List<PatientAllergyResponse> allergies,
                                       List<ClinicalAlertResponse> alerts, List<ProblemListEntryResponse> activeProblems,
                                       boolean noKnownAllergiesRecorded) {
    }

    /** A corrected document version; the previous version is retained and marked inactive. */
    public record NewDocumentVersionRequest(
            @NotBlank @Size(max = 500) String storageKey,
            @NotBlank @Pattern(regexp = "^(application/pdf|image/(png|jpeg)|text/plain|application/dicom)$",
                    message = "Only PDF, PNG, JPEG, plain text or DICOM documents are accepted") String contentType,
            @NotNull Long sizeBytes,
            @NotBlank @Pattern(regexp = "^[a-f0-9]{64}$", message = "Checksum must be a SHA-256 hex digest") String sha256,
            @NotBlank(message = "Reason for the new version is required") @Size(max = 500) String reason) {
    }
}
