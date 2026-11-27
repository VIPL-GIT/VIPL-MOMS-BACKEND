package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.PriceListEntryResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import java.util.UUID;

/** Business operations for Tariff price master data. */
public interface PriceListEntryService {

    PriceListEntryResponse create(PriceListEntryRequest request);

    PriceListEntryResponse get(UUID id);

    PriceListEntryResponse update(UUID id, PriceListEntryRequest request);

    PageResponse<PriceListEntryResponse> list(UUID serviceId, TariffClass tariffClass, CatalogStatus status, String q, int page, int size, String sort);

    PriceListEntryResponse changeStatus(UUID id, PriceListEntryStatusRequest request);
}
