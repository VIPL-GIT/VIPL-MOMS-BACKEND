package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.AdmissionOverview;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.MedicationStatus;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.OverviewRequest;
import com.tattvamedha.moms.treatment.service.impl.MedicationStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Phase 23: the doctor's medication status (order / pharmacy / nursing) and the ward-round list counts. */
@Tag(name = "Medication status")
@RestController
@RequestMapping("/api/v1/treatments/admissions")
public class MedicationStatusController {

    private final MedicationStatusService service;

    public MedicationStatusController(MedicationStatusService service) {
        this.service = service;
    }

    @GetMapping("/{admissionId}/medication-status")
    @Operation(summary = "Each medicine of an admission with its order, pharmacy and nursing administration status")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'treatment.medication.administer')")
    public ApiResponse<MedicationStatus> medicationStatus(@PathVariable UUID admissionId, @RequestParam(required = false) UUID encounterId) {
        return ApiResponse.ok(service.medicationStatus(admissionId, encounterId));
    }

    @PostMapping("/overview")
    @Operation(summary = "Medicine, dose, infusion and investigation counts for a list of admissions (doctor's ward rounds)")
    @PreAuthorize("hasAuthority('treatment.read')")
    public ApiResponse<List<AdmissionOverview>> overview(@Valid @RequestBody OverviewRequest request) {
        return ApiResponse.ok(service.overview(request.admissions()));
    }
}
