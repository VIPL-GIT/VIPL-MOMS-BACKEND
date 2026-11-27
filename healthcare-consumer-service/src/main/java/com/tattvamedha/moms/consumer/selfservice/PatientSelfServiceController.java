package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** MOMS Patient app: link my app account to my hospital patient record, and see my linked patients. */
@RestController
public class PatientSelfServiceController {

    private final PatientAppLinkService links;

    public PatientSelfServiceController(PatientAppLinkService links) {
        this.links = links;
    }

    public record LinkRequest(@NotNull(message = "Choose the hospital organisation") UUID tenantId,
                              @NotBlank(message = "Enter the UHID printed on your hospital card") @Size(max = 30) String uhid,
                              @NotNull(message = "Enter your date of birth") LocalDate dateOfBirth) {
    }

    public record VerifyRequest(@NotBlank @Pattern(regexp = "\\d{6}", message = "Enter the 6-digit code") String code) {
    }

    @PostMapping("/api/v1/healthcare-consumers/me/link-requests")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<PatientAppLinkService.LinkChallenge> request(@Valid @RequestBody LinkRequest r) {
        return ApiResponse.ok("LINK_CODE_SENT", "We sent a code to your registered mobile number.",
                links.request(r.tenantId(), r.uhid(), r.dateOfBirth()));
    }

    @PostMapping("/api/v1/healthcare-consumers/me/link-requests/{challengeId}/verify")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<PatientAppLinkService.LinkedPatient> verify(@PathVariable UUID challengeId, @Valid @RequestBody VerifyRequest r) {
        return ApiResponse.ok("PATIENT_LINKED", "Your hospital record is now linked to this app.", links.verify(challengeId, r.code()));
    }

    @GetMapping("/api/v1/healthcare-consumers/me/patients")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<PatientAppLinkService.LinkedPatient>> mine() {
        return ApiResponse.ok(links.mine());
    }

    @DeleteMapping("/api/v1/healthcare-consumers/me/patients/{patientId}")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<Void> unlink(@PathVariable UUID patientId) {
        links.unlink(patientId);
        return ApiResponse.ok("PATIENT_UNLINKED", "The record was removed from this app.", null);
    }

    /** notification-service: app accounts that receive this patient's push and in-app notifications. */
    @GetMapping("/internal/patients/{patientId}/app-accounts")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> appAccounts(@PathVariable UUID patientId) {
        return Map.of("userIds", links.appAccounts(patientId).stream().map(UUID::toString).toList());
    }

    /** Patient-facing endpoints of other services: which patients an app account may see. */
    @GetMapping("/internal/app-accounts/{userId}/patients")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> patientsOf(@PathVariable UUID userId) {
        return Map.of("patients", links.patientsOf(userId));
    }
}
