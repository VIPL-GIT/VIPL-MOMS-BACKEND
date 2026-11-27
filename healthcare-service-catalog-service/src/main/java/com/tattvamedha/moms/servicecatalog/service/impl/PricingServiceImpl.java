package com.tattvamedha.moms.servicecatalog.service.impl;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.servicecatalog.dto.response.ResolvedPrice;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.PriceListEntry;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import com.tattvamedha.moms.servicecatalog.repository.HealthcareServiceRepository;
import com.tattvamedha.moms.servicecatalog.repository.PriceListEntryRepository;
import com.tattvamedha.moms.servicecatalog.service.PricingService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PricingServiceImpl implements PricingService {

    private final HealthcareServiceRepository services;
    private final PriceListEntryRepository prices;
    private final ScopeResolver scopes;

    @Override
    @Transactional(readOnly = true)
    public ResolvedPrice resolve(UUID serviceId, TariffClass tariffClass, LocalDate onDate) {
        Scope scope = scopes.hospitalScope();
        TariffClass tariff = tariffClass == null ? TariffClass.GENERAL : tariffClass;
        LocalDate date = onDate == null ? LocalDate.now() : onDate;
        HealthcareService service = services.findByIdAndTenantIdAndHospitalId(serviceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare service"));
        if (service.getStatus() != CatalogStatus.ACTIVE) {
            throw new BusinessRuleException("SERVICE_INACTIVE", "The service '" + service.getName() + "' is not currently offered.");
        }
        List<PriceListEntry> tariffPrices = prices.findEffective(scope.tenantId(), scope.hospitalId(), serviceId, tariff, date);
        boolean fromTariff = !tariffPrices.isEmpty();
        var unit = fromTariff ? tariffPrices.get(0).getPrice() : service.getBasePrice();
        log.debug("Resolved price serviceId={} tariff={} source={}", serviceId, tariff, fromTariff ? "TARIFF" : "BASE");
        return new ResolvedPrice(service.getId(), service.getCode(), service.getName(), service.getServiceType(),
                service.getDepartmentId(), tariff, date, unit, service.getTaxPercent(), service.getHsnSacCode(),
                service.isDiscountAllowed(), fromTariff ? "TARIFF" : "BASE");
    }
}
