package com.tattvamedha.moms.inventory.approval;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings.Setting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hospital setting: must a requisition or purchase order be approved by someone other than the person who raised it
 * (default)? Read by stores staff (the screens say who may approve); changed only with
 * hospital.report-verification.manage and a reason. Every change is audited.
 */
@RestController
@RequestMapping("/api/v1/inventory/settings/second-person/{area}")
public class ProcurementApprovalSettingsController {

    public record UpdateRequest(@NotNull Boolean secondPersonRequired, @NotBlank @Size(min = 3, max = 500) String reason) {
    }

    private final ProcurementApprovalChecks checks;
    private final ScopeResolver scopes;

    public ProcurementApprovalSettingsController(ProcurementApprovalChecks checks, ScopeResolver scopes) {
        this.checks = checks;
        this.scopes = scopes;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('inventory.read', 'inventory.procurement.approve', 'hospital.report-verification.manage')")
    public ApiResponse<Setting> get(@PathVariable String area) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(checks.get(area, scope.tenantId(), scope.hospitalId()));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('hospital.report-verification.manage')")
    public ApiResponse<Setting> update(@PathVariable String area, @Valid @RequestBody UpdateRequest request) {
        Scope scope = scopes.hospitalScope();
        Setting saved = checks.update(area, scope.tenantId(), scope.hospitalId(), request.secondPersonRequired(), request.reason(),
                scope.actor().auditId(), ActorResolver.currentDisplayName());
        String what = ProcurementApprovalChecks.REQUISITION.equals(saved.area()) ? "requisition" : "purchase order";
        return ApiResponse.ok("SECOND_PERSON_CHECK_UPDATED", saved.secondPersonRequired()
                ? "A " + what + " must now be approved by someone other than the person who raised it."
                : "The person who raised a " + what + " may now approve it.", saved);
    }
}
