package com.tattvamedha.moms.billing.approval;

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
 * Hospital setting: must a discount or refund be approved by someone other than the person who asked for it
 * (default)? Read by billing staff (the screens say who may approve); changed only with
 * hospital.report-verification.manage and a reason. Every change is audited.
 */
@RestController
@RequestMapping("/api/v1/billing/settings/second-person/{area}")
public class BillingApprovalSettingsController {

    public record UpdateRequest(@NotNull Boolean secondPersonRequired, @NotBlank @Size(min = 3, max = 500) String reason) {
    }

    private final BillingApprovalChecks checks;
    private final ScopeResolver scopes;

    public BillingApprovalSettingsController(BillingApprovalChecks checks, ScopeResolver scopes) {
        this.checks = checks;
        this.scopes = scopes;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('billing.read', 'billing.discount.approve', 'billing.refund.approve', 'hospital.report-verification.manage')")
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
        String what = BillingApprovalChecks.DISCOUNT.equals(saved.area()) ? "discount" : "refund";
        return ApiResponse.ok("SECOND_PERSON_CHECK_UPDATED", saved.secondPersonRequired()
                ? "A " + what + " must now be approved by someone other than the person who asked for it."
                : "The person who asked for a " + what + " may now approve it, within their own limit.", saved);
    }
}
