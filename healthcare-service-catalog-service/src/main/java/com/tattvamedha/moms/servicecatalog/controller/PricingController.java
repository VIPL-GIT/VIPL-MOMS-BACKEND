package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.servicecatalog.dto.response.ResolvedPrice;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import com.tattvamedha.moms.servicecatalog.service.PricingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/healthcare-services/services")
@Tag(name = "Pricing")
@RequiredArgsConstructor
public class PricingController {

    private final PricingService pricing;

    @GetMapping("/{serviceId}/price")
    @Operation(summary = "Resolve the effective price for a tariff class on a date")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'billing.read', 'internal.service')")
    public ApiResponse<ResolvedPrice> price(@PathVariable UUID serviceId,
                                            @RequestParam(required = false) TariffClass tariffClass,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate onDate) {
        return ApiResponse.ok(pricing.resolve(serviceId, tariffClass, onDate));
    }
}
