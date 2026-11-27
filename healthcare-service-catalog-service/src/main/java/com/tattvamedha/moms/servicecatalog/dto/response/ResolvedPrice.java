package com.tattvamedha.moms.servicecatalog.dto.response;

import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Authoritative price of a service for a tariff class on a date. Billing stores these values on the charge line,
 * so later catalog changes never alter historic invoices.
 */
public record ResolvedPrice(
        UUID serviceId,
        String serviceCode,
        String serviceName,
        ServiceType serviceType,
        UUID departmentId,
        TariffClass tariffClass,
        LocalDate priceDate,
        BigDecimal unitPrice,
        BigDecimal taxPercent,
        String hsnSacCode,
        boolean discountAllowed,
        String priceSource) {
}
