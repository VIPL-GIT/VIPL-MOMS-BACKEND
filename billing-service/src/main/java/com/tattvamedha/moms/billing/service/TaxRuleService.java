package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.TaxRule;
import com.tattvamedha.moms.billing.repository.TaxRuleRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 24: GST rules that override the catalogue rate (e.g. room rent above Rs. 5,000/day outside ICU). The most
 * specific active rule wins: the hospital's own, then its tenant's, then the platform default.
 */
@Service
@RequiredArgsConstructor
public class TaxRuleService {

    private final TaxRuleRepository rules;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    /** The rate a rule sets, or null when no rule applies (the catalogue rate stands). */
    public record Applied(BigDecimal ratePercent, String hsnSacCode, String basis) {
    }

    public record TaxRuleRequest(@NotBlank @Size(max = 200) String name, @NotBlank @Size(max = 40) String chargeCategory,
                                 @DecimalMin("0") BigDecimal minUnitPriceExclusive,
                                 @NotNull @DecimalMin("0") @DecimalMax("40") BigDecimal ratePercent,
                                 @Size(max = 12) String hsnSacCode, @Size(max = 300) String excludeTariffClasses,
                                 @Size(max = 300) String excludeWardTypes, @NotNull LocalDate effectiveFrom, LocalDate effectiveTo,
                                 @Size(max = 500) String legalReference, @Size(max = 500) String reviewNote) {
    }

    public record TaxRuleView(UUID id, String level, String name, String chargeCategory, BigDecimal minUnitPriceExclusive,
                              BigDecimal ratePercent, String hsnSacCode, String excludeTariffClasses, String excludeWardTypes,
                              LocalDate effectiveFrom, LocalDate effectiveTo, String status, String legalReference, String reviewNote) {
    }

    @Transactional(readOnly = true)
    public Applied apply(UUID tenantId, UUID hospitalId, String category, BigDecimal unitPrice, String tariffClass, String wardType,
                         LocalDate onDate) {
        if (category == null) {
            return null;
        }
        LocalDate day = onDate == null ? LocalDate.now() : onDate;
        return rules.visible(tenantId, hospitalId, category).stream()
                .filter(r -> !day.isBefore(r.getEffectiveFrom()) && (r.getEffectiveTo() == null || !day.isAfter(r.getEffectiveTo())))
                .sorted(Comparator.comparingInt((TaxRule r) -> r.getHospitalId() != null ? 0 : r.getTenantId() != null ? 1 : 2))
                .findFirst()
                .map(r -> {
                    boolean excluded = listed(r.getExcludeTariffClasses(), tariffClass) || listed(r.getExcludeWardTypes(), wardType);
                    boolean above = r.getMinUnitPriceExclusive() == null || (unitPrice != null && unitPrice.compareTo(r.getMinUnitPriceExclusive()) > 0);
                    if (excluded || !above) {
                        return new Applied(BigDecimal.ZERO, r.getHsnSacCode(), "RULE_EXEMPT:" + r.getId());
                    }
                    return new Applied(r.getRatePercent(), r.getHsnSacCode(), "RULE:" + r.getId());
                })
                .orElse(null);
    }

    private static boolean listed(String csv, String value) {
        if (csv == null || value == null) {
            return false;
        }
        return Arrays.stream(csv.split(",")).map(s -> s.trim().toUpperCase(Locale.ROOT)).anyMatch(value.toUpperCase(Locale.ROOT)::equals);
    }

    @Transactional(readOnly = true)
    public List<TaxRuleView> list() {
        Scope scope = scopes.hospitalScope();
        return rules.allVisible(scope.tenantId(), scope.hospitalId()).stream().map(TaxRuleService::view).toList();
    }

    /** A hospital-level rule. Platform defaults cannot be edited here; a hospital rule for the same category overrides them. */
    @Transactional
    public TaxRuleView create(TaxRuleRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.effectiveTo() != null && r.effectiveTo().isBefore(r.effectiveFrom())) {
            throw new BusinessRuleException("TAX_RULE_DATES", "The end date cannot be before the start date.");
        }
        TaxRule t = new TaxRule();
        t.setTenantId(scope.tenantId());
        t.setHospitalId(scope.hospitalId());
        t.setName(r.name().trim());
        t.setChargeCategory(r.chargeCategory().trim().toUpperCase(Locale.ROOT));
        t.setMinUnitPriceExclusive(r.minUnitPriceExclusive());
        t.setRatePercent(r.ratePercent());
        t.setHsnSacCode(r.hsnSacCode());
        t.setExcludeTariffClasses(r.excludeTariffClasses());
        t.setExcludeWardTypes(r.excludeWardTypes());
        t.setEffectiveFrom(r.effectiveFrom());
        t.setEffectiveTo(r.effectiveTo());
        t.setLegalReference(r.legalReference());
        t.setReviewNote(r.reviewNote());
        rules.save(t);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "TAX_RULE_CREATED", "TaxRule", t.getId(), null,
                t.getChargeCategory() + " " + t.getRatePercent() + "%");
        return view(t);
    }

    @Transactional
    public TaxRuleView deactivate(UUID id) {
        Scope scope = scopes.hospitalScope();
        TaxRule t = rules.findById(id).filter(x -> scope.tenantId().equals(x.getTenantId()) && scope.hospitalId().equals(x.getHospitalId()))
                .orElseThrow(() -> new ResourceNotFoundException("TAX_RULE_NOT_FOUND", "Only this hospital's own tax rules can be changed here."));
        t.setStatus("INACTIVE");
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "TAX_RULE_DEACTIVATED", "TaxRule", t.getId(), null, t.getName());
        return view(t);
    }

    static TaxRuleView view(TaxRule t) {
        String level = t.getHospitalId() != null ? "HOSPITAL" : t.getTenantId() != null ? "ORGANISATION" : "PLATFORM_DEFAULT";
        return new TaxRuleView(t.getId(), level, t.getName(), t.getChargeCategory(), t.getMinUnitPriceExclusive(), t.getRatePercent(),
                t.getHsnSacCode(), t.getExcludeTariffClasses(), t.getExcludeWardTypes(), t.getEffectiveFrom(), t.getEffectiveTo(),
                t.getStatus(), t.getLegalReference(), t.getReviewNote());
    }
}
