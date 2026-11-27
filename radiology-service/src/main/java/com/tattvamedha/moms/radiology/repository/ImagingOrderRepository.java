package com.tattvamedha.moms.radiology.repository;

import com.tattvamedha.moms.radiology.entity.ImagingOrder;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.Priority;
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

/** Persistence for Imaging order. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ImagingOrderRepository extends JpaRepository<ImagingOrder, UUID>, JpaSpecificationExecutor<ImagingOrder> {

    Optional<ImagingOrder> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<ImagingOrder> findByTenantIdAndHospitalIdAndClinicalOrderId(UUID t, UUID h, UUID clinicalOrderId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ImagingOrder o where o.id = :id and o.tenantId = :t and o.hospitalId = :h")
    Optional<ImagingOrder> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    /** Links open orders of a service that arrived before its examination was configured. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update ImagingOrder o set o.examination = :examination
            where o.tenantId = :t and o.hospitalId = :h and o.serviceId = :serviceId and o.examination is null
              and o.status not in (com.tattvamedha.moms.radiology.entity.enums.ImagingStatus.VERIFIED,
                                   com.tattvamedha.moms.radiology.entity.enums.ImagingStatus.CANCELLED)""")
    int linkUnconfigured(@Param("t") UUID t, @Param("h") UUID h, @Param("serviceId") UUID serviceId,
                         @Param("examination") com.tattvamedha.moms.radiology.entity.ImagingExamination examination);
}
