package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ReasonRequest;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.AdministrationView;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.CompleteReferralRequest;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.EnteredInErrorRequest;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.MedicationChart;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.RecordAdministrationRequest;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.ReferralResponseRequest;
import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.service.impl.ClinicalFollowThroughService;
import com.tattvamedha.moms.treatment.service.impl.ClinicalFollowThroughService.Box;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Referrals being answered, single medicines being stopped, and the inpatient medication chart. */
@RestController
@RequestMapping("/api/v1/treatments")
@RequiredArgsConstructor
public class FollowThroughController {

    private static final String ADMINISTER = "hasAuthority('treatment.medication.administer')";

    private final ClinicalFollowThroughService service;

    @GetMapping("/referrals")
    @PreAuthorize("hasAuthority('treatment.read')")
    public ApiResponse<PageResponse<ReferralResponse>> referrals(@RequestParam(defaultValue = "MINE") Box box,
                                                                 @RequestParam(required = false) ReferralStatus status,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.inbox(box, status, page, size));
    }

    @PostMapping("/referrals/{id}/accept")
    @PreAuthorize("hasAuthority('treatment.encounter.manage')")
    public ApiResponse<ReferralResponse> accept(@PathVariable UUID id, @Valid @RequestBody(required = false) ReferralResponseRequest r) {
        return ApiResponse.ok("REFERRAL_ACCEPTED", "Referral accepted", service.accept(id, r == null ? null : r.note()));
    }

    @PostMapping("/referrals/{id}/decline")
    @PreAuthorize("hasAuthority('treatment.encounter.manage')")
    public ApiResponse<ReferralResponse> decline(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return ApiResponse.ok("REFERRAL_DECLINED", "Referral declined", service.decline(id, r.reason()));
    }

    @PostMapping("/referrals/{id}/complete")
    @PreAuthorize("hasAuthority('treatment.encounter.manage')")
    public ApiResponse<ReferralResponse> complete(@PathVariable UUID id, @Valid @RequestBody(required = false) CompleteReferralRequest r) {
        return ApiResponse.ok("REFERRAL_COMPLETED", "Referral completed", service.complete(id, r));
    }

    @PostMapping("/prescriptions/{prescriptionId}/items/{itemId}/discontinue")
    @PreAuthorize("hasAuthority('treatment.prescribe')")
    public ApiResponse<PrescriptionItemResponse> discontinue(@PathVariable UUID prescriptionId, @PathVariable UUID itemId,
                                                             @Valid @RequestBody ReasonRequest r) {
        return ApiResponse.ok("MEDICINE_DISCONTINUED", "Medicine stopped", service.discontinue(prescriptionId, itemId, r.reason()));
    }

    @GetMapping("/medication-chart")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'treatment.medication.administer')")
    public ApiResponse<MedicationChart> chart(@RequestParam UUID admissionId, @RequestParam(required = false) UUID encounterId) {
        return ApiResponse.ok(service.chart(admissionId, encounterId));
    }

    @PostMapping("/prescription-items/{itemId}/administrations")
    @PreAuthorize(ADMINISTER)
    public ResponseEntity<ApiResponse<AdministrationView>> record(@PathVariable UUID itemId, @Valid @RequestBody RecordAdministrationRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("MEDICATION_CHARTED", "Dose recorded", service.record(itemId, r)));
    }

    @PostMapping("/medication-administrations/{id}/entered-in-error")
    @PreAuthorize(ADMINISTER)
    public ApiResponse<AdministrationView> enteredInError(@PathVariable UUID id, @Valid @RequestBody EnteredInErrorRequest r) {
        return ApiResponse.ok("MEDICATION_ENTRY_IN_ERROR", "Entry marked as entered in error", service.enteredInError(id, r.reason()));
    }
}
