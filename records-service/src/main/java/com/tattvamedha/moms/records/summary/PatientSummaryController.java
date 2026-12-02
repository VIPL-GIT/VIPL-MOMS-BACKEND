package com.tattvamedha.moms.records.summary;

import com.tattvamedha.moms.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Phase 23 (patient app): the signed-in patient's finalized visit and discharge summaries. Drafts are never shown. */
@Tag(name = "Patient app - summaries")
@RestController
@RequestMapping("/api/v1/records/me/summaries")
public class PatientSummaryController {

    private final ClinicalSummaryService service;

    public PatientSummaryController(ClinicalSummaryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Finalized OPD visit and IPD discharge summaries of the patients linked to this app account")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<ClinicalSummaryService.SummaryRow>> mine(@RequestParam(required = false) UUID patientId) {
        return ApiResponse.ok(service.mine(patientId));
    }

    @GetMapping("/{id}/pdf")
    @Operation(summary = "The finalized PDF (authenticated download; no public link)")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean download) {
        return ClinicalSummaryController.pdfResponse(service.minePdf(id), download);
    }
}
