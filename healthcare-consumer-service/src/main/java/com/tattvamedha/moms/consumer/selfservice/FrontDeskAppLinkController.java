package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Front desk: the patient's Swastya app access on the patient record (web portal "Patient app" panel). */
@RestController
public class FrontDeskAppLinkController {

    private final FrontDeskAppLinkService service;

    public FrontDeskAppLinkController(FrontDeskAppLinkService service) {
        this.service = service;
    }

    public record LinkRequest(@Size(max = 10) String matchedBy, boolean identityChecked, @Size(max = 20) String relationship) {
    }

    public record UnlinkRequest(@Size(max = 80) String reason) {
    }

    @GetMapping("/api/v1/healthcare-consumers/patients/{patientId}/app-access")
    @PreAuthorize("hasAuthority('healthcare.consumer.read')")
    public ApiResponse<FrontDeskAppLinkService.AppStatus> status(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.status(patientId));
    }

    @PostMapping("/api/v1/healthcare-consumers/patients/{patientId}/app-access/links")
    @PreAuthorize("hasAuthority('healthcare.consumer.app-link.manage')")
    public ApiResponse<FrontDeskAppLinkService.AppStatus> link(@PathVariable UUID patientId, @Valid @RequestBody LinkRequest r) {
        return ApiResponse.ok("PATIENT_APP_LINKED", "The record is linked. The patient now sees it in the Swastya app.",
                service.link(patientId, r.matchedBy(), r.identityChecked(), r.relationship()));
    }

    @PostMapping("/api/v1/healthcare-consumers/patients/{patientId}/app-access/links/{linkId}/remove")
    @PreAuthorize("hasAuthority('healthcare.consumer.app-link.manage')")
    public ApiResponse<FrontDeskAppLinkService.AppStatus> unlink(@PathVariable UUID patientId, @PathVariable UUID linkId,
                                                                 @Valid @RequestBody UnlinkRequest r) {
        return ApiResponse.ok("PATIENT_APP_UNLINKED", "The app account can no longer see this record.", service.unlink(patientId, linkId, r.reason()));
    }

    @PostMapping("/api/v1/healthcare-consumers/patients/{patientId}/app-access/invitation")
    @PreAuthorize("hasAuthority('healthcare.consumer.app-link.manage')")
    public ApiResponse<List<String>> invite(@PathVariable UUID patientId) {
        List<String> to = service.invite(patientId);
        return ApiResponse.ok("PATIENT_APP_INVITED", "App invitation sent to " + String.join(" and ", to) + ".", to);
    }
}
