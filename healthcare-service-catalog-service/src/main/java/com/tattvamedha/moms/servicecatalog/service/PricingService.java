package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.servicecatalog.dto.response.ResolvedPrice;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import java.time.LocalDate;
import java.util.UUID;

/** Price resolution used by appointment, order and billing workflows. */
public interface PricingService {

    ResolvedPrice resolve(UUID serviceId, TariffClass tariffClass, LocalDate onDate);
}
