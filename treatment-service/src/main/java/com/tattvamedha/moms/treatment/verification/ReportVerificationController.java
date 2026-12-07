package com.tattvamedha.moms.treatment.verification;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings;
import com.tattvamedha.moms.common.verification.ReportVerificationSettings.Setting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hospital setting: must procedure and ECG reports be verified by a second person (default), or may the person who entered them
 * verify them? Read by everyone who works with these reports (the screens explain who may verify); changed only
 * with hospital.report-verification.manage and a reason.
 */
@RestController
@RequestMapping("/api/v1/treatments/settings/report-verification")
public class ReportVerificationController {

    public record UpdateRequest(@NotNull Boolean secondPersonRequired, @NotBlank @Size(min = 3, max = 500) String reason) {
    }

    private final ReportVerificationSettings settings;
    private final ScopeResolver scopes;

    public ReportVerificationController(ReportVerificationSettings settings, ScopeResolver scopes) {
        this.settings = settings;
        this.scopes = scopes;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('procedure.report', 'procedure.verify', 'hospital.report-verification.manage')")
    public ApiResponse<Setting> get() {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(settings.get(scope.tenantId(), scope.hospitalId()));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('hospital.report-verification.manage')")
    public ApiResponse<Setting> update(@Valid @RequestBody UpdateRequest request) {
        Scope scope = scopes.hospitalScope();
        Setting saved = settings.update(scope.tenantId(), scope.hospitalId(), request.secondPersonRequired(), request.reason(),
                scope.actor().auditId(), ActorResolver.currentDisplayName());
        return ApiResponse.ok("REPORT_VERIFICATION_UPDATED", saved.secondPersonRequired()
                ? "A second person must now verify procedure and ECG reports."
                : "The person who entered procedure and ECG reports may now verify them.", saved);
    }
}
