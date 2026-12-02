package com.tattvamedha.moms.consumer.card;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.consumer.card.PatientCardService.Card;
import com.tattvamedha.moms.consumer.card.PatientCardService.ScanResult;
import com.tattvamedha.moms.consumer.selfservice.PatientAppLinkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Phase 25b: the patient's main barcode (patient card) and scanning a patient. */
@RestController
@Tag(name = "Patient card and scan")
public class PatientCardController {

    private final PatientCardService cards;
    private final PatientAppLinkService appLinks;

    public PatientCardController(PatientCardService cards, PatientAppLinkService appLinks) {
        this.cards = cards;
        this.appLinks = appLinks;
    }

    @GetMapping("/api/v1/healthcare-consumers/patients/{patientId}/card")
    @Operation(summary = "The patient's card (barcode); issued on first request")
    @PreAuthorize("hasAuthority('healthcare.consumer.read')")
    public ApiResponse<Card> card(@PathVariable UUID patientId) {
        return ApiResponse.ok(cards.card(patientId));
    }

    @PostMapping("/api/v1/healthcare-consumers/patients/{patientId}/card/printed")
    @PreAuthorize("hasAuthority('healthcare.consumer.card.manage')")
    public ApiResponse<Card> printed(@PathVariable UUID patientId) {
        return ApiResponse.ok(cards.printed(patientId));
    }

    @PostMapping("/api/v1/healthcare-consumers/patients/{patientId}/card/replace")
    @Operation(summary = "Replace a lost or damaged card (the old barcode stops working)")
    @PreAuthorize("hasAuthority('healthcare.consumer.card.manage')")
    public ApiResponse<Card> replace(@PathVariable UUID patientId, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("PATIENT_CARD_REPLACED", "New card issued; the old one no longer works.", cards.replace(patientId, body.get("reason")));
    }

    @PostMapping("/api/v1/healthcare-consumers/scan")
    @Operation(summary = "Identify a patient from a scanned card, wristband, UHID or MRN (opens nothing by itself)")
    @PreAuthorize("hasAuthority('healthcare.consumer.read')")
    public ApiResponse<ScanResult> scan(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(cards.scan(body.get("code")));
    }

    @GetMapping("/api/v1/healthcare-consumers/me/patients/{patientId}/card")
    @Operation(summary = "Patient app: my hospital card")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<Card> mine(@PathVariable UUID patientId) {
        UUID tenant = appLinks.mine().stream().filter(l -> l.patientId().equals(patientId)).findFirst()
                .orElseThrow(() -> new com.tattvamedha.moms.common.exception.ResourceNotFoundException("Patient")).tenantId();
        return ApiResponse.ok(cards.mine(tenant, patientId));
    }
}
