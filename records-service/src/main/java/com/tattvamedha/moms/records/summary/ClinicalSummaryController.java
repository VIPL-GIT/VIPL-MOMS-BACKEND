package com.tattvamedha.moms.records.summary;

import com.tattvamedha.moms.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Phase 23: OPD Visit Summaries and IPD Discharge Summaries for hospital staff. Drafts need
 * {@code clinical.summary.draft} or {@code clinical.summary.finalize}; finalized versions {@code clinical.summary.read}.
 */
@Tag(name = "Clinical summaries")
@RestController
@RequestMapping("/api/v1/records/summaries")
public class ClinicalSummaryController {

    private static final String ANY = "hasAnyAuthority('clinical.summary.read', 'clinical.summary.draft', 'clinical.summary.finalize')";
    private static final String WRITE = "hasAnyAuthority('clinical.summary.draft', 'clinical.summary.finalize')";

    private final ClinicalSummaryService service;

    public ClinicalSummaryController(ClinicalSummaryService service) {
        this.service = service;
    }

    public record PrepareRequest(@NotBlank String summaryType, @NotNull UUID sourceId) {
    }

    public record InputRequest(@NotNull Map<String, Object> input, long rowVersion) {
    }

    public record FinalizeRequest(long rowVersion) {
    }

    public record AmendRequest(@NotBlank(message = "Give the reason for the amendment") @Size(max = 1000) String reason) {
    }

    @PostMapping
    @Operation(summary = "Prepare the draft summary of a completed OPD encounter or a discharged admission (or open the existing draft)")
    @PreAuthorize(WRITE)
    public ApiResponse<ClinicalSummaryService.SummaryView> prepare(@Valid @RequestBody PrepareRequest r) {
        return ApiResponse.ok("SUMMARY_DRAFT_READY", "Draft summary ready", service.prepare(r.summaryType(), r.sourceId()));
    }

    @GetMapping
    @Operation(summary = "Summaries of this hospital (drafts only for those who prepare them)")
    @PreAuthorize(ANY)
    public ApiResponse<ClinicalSummaryService.PageResult> list(@RequestParam(required = false) UUID patientId,
                                                               @RequestParam(required = false) String summaryType,
                                                               @RequestParam(required = false) String status,
                                                               @RequestParam(required = false) String q,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(patientId, summaryType, status, q, page, size));
    }

    @GetMapping("/by-source")
    @Operation(summary = "Versions of the summary of one encounter or admission")
    @PreAuthorize(ANY)
    public ApiResponse<List<ClinicalSummaryService.SummaryRow>> bySource(@RequestParam String summaryType, @RequestParam UUID sourceId) {
        return ApiResponse.ok(service.forSource(summaryType, sourceId));
    }

    @GetMapping("/{id}")
    @PreAuthorize(ANY)
    public ApiResponse<ClinicalSummaryService.SummaryView> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}/input")
    @Operation(summary = "Save the doctor's text of a draft")
    @PreAuthorize(WRITE)
    public ApiResponse<ClinicalSummaryService.SummaryView> input(@PathVariable UUID id, @Valid @RequestBody InputRequest r) {
        return ApiResponse.ok("SUMMARY_SAVED", "Draft saved", service.saveInput(id, r.input(), r.rowVersion()));
    }

    @PostMapping("/{id}/refresh")
    @Operation(summary = "Read the patient's records again into the draft")
    @PreAuthorize(WRITE)
    public ApiResponse<ClinicalSummaryService.SummaryView> refresh(@PathVariable UUID id) {
        return ApiResponse.ok("SUMMARY_REFRESHED", "Draft updated from the records", service.refresh(id));
    }

    @PostMapping("/{id}/finalize")
    @Operation(summary = "Finalize (sign) a draft: the PDF is stored and the version never changes")
    @PreAuthorize("hasAuthority('clinical.summary.finalize')")
    public ApiResponse<ClinicalSummaryService.SummaryView> finalizeSummary(@PathVariable UUID id, @RequestBody FinalizeRequest r) {
        return ApiResponse.ok("SUMMARY_FINALIZED", "Summary finalized", service.finalizeSummary(id, r.rowVersion()));
    }

    @PostMapping("/{id}/amend")
    @Operation(summary = "Start a corrected version of a finalized summary (reason required)")
    @PreAuthorize("hasAuthority('clinical.summary.finalize')")
    public ApiResponse<ClinicalSummaryService.SummaryView> amend(@PathVariable UUID id, @Valid @RequestBody AmendRequest r) {
        return ApiResponse.ok("SUMMARY_AMENDMENT_STARTED", "Amendment started", service.amend(id, r.reason()));
    }

    @GetMapping("/{id}/pdf")
    @Operation(summary = "The PDF: stored file for a finalized version, a DRAFT-marked preview for a draft")
    @PreAuthorize(ANY)
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean download) {
        return pdfResponse(service.pdf(id), download);
    }

    static ResponseEntity<byte[]> pdfResponse(ClinicalSummaryService.Pdf pdf, boolean download) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                        .filename(pdf.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf.bytes());
    }
}
