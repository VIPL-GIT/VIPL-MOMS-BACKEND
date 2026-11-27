package com.tattvamedha.moms.servicecatalog.repository;

import com.tattvamedha.moms.servicecatalog.entity.PriceListEntry;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for Tariff price. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PriceListEntryRepository extends JpaRepository<PriceListEntry, UUID>, JpaSpecificationExecutor<PriceListEntry> {

    Optional<PriceListEntry> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Query("select p from PriceListEntry p where p.tenantId = :t and p.hospitalId = :h and p.service.id = :serviceId and p.tariffClass = :tariff and p.status = com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus.ACTIVE and p.effectiveFrom <= :onDate and (p.effectiveTo is null or p.effectiveTo >= :onDate) order by p.effectiveFrom desc")
    List<PriceListEntry> findEffective(@Param("t") UUID t, @Param("h") UUID h, @Param("serviceId") UUID serviceId, @Param("tariff") com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass tariff, @Param("onDate") LocalDate onDate);
}
