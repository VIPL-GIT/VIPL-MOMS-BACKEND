package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service reads of a verification (healthcare-consumer-service links the verified ABHA). */
@RestController
@RequestMapping("/api/v1/integrations/internal/abdm")
public class AbdmInternalController {

    private final AbhaVerificationService verifications;

    public AbdmInternalController(AbhaVerificationService verifications) {
        this.verifications = verifications;
    }

    public record Consume(@NotNull UUID patientId, UUID linkId) {
    }

    @GetMapping("/verifications/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AbhaVerificationService.InternalVerification> get(@PathVariable UUID id,
                                                                         @RequestHeader(ScopeResolver.TENANT_HEADER) UUID tenantId) {
        return ApiResponse.ok(verifications.internal(tenantId, id));
    }

    @PostMapping("/verifications/{id}/consume")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> consume(@PathVariable UUID id, @RequestHeader(ScopeResolver.TENANT_HEADER) UUID tenantId,
                                     @Valid @RequestBody Consume r) {
        verifications.consume(tenantId, id, r.patientId());
        return ApiResponse.ok("VERIFICATION_CONSUMED", "Verification used.", null);
    }
}
