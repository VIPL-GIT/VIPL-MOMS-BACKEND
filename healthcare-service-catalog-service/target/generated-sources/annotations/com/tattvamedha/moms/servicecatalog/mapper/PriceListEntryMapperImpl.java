package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.PriceListEntryResponse;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.PriceListEntry;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:41+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PriceListEntryMapperImpl implements PriceListEntryMapper {

    @Override
    public PriceListEntryResponse toResponse(PriceListEntry entity) {
        if ( entity == null ) {
            return null;
        }

        UUID serviceId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        TariffClass tariffClass = null;
        BigDecimal price = null;
        LocalDate effectiveFrom = null;
        LocalDate effectiveTo = null;
        CatalogStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        serviceId = entityServiceId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        tariffClass = entity.getTariffClass();
        price = entity.getPrice();
        effectiveFrom = entity.getEffectiveFrom();
        effectiveTo = entity.getEffectiveTo();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PriceListEntryResponse priceListEntryResponse = new PriceListEntryResponse( id, tenantId, hospitalId, serviceId, tariffClass, price, effectiveFrom, effectiveTo, status, createdAt, updatedAt, version );

        return priceListEntryResponse;
    }

    @Override
    public PriceListEntry toEntity(PriceListEntryRequest request) {
        if ( request == null ) {
            return null;
        }

        PriceListEntry priceListEntry = new PriceListEntry();

        priceListEntry.setTariffClass( request.tariffClass() );
        priceListEntry.setPrice( request.price() );
        priceListEntry.setEffectiveFrom( request.effectiveFrom() );
        priceListEntry.setEffectiveTo( request.effectiveTo() );

        return priceListEntry;
    }

    @Override
    public void update(PriceListEntryRequest request, PriceListEntry entity) {
        if ( request == null ) {
            return;
        }

        entity.setTariffClass( request.tariffClass() );
        entity.setPrice( request.price() );
        entity.setEffectiveFrom( request.effectiveFrom() );
        entity.setEffectiveTo( request.effectiveTo() );
    }

    private UUID entityServiceId(PriceListEntry priceListEntry) {
        HealthcareService service = priceListEntry.getService();
        if ( service == null ) {
            return null;
        }
        return service.getId();
    }
}
