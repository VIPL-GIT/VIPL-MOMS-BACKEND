package com.tattvamedha.moms.laboratory.repository;

import com.tattvamedha.moms.laboratory.entity.LabOrder;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;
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

/** Persistence for Lab order. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface LabOrderRepository extends JpaRepository<LabOrder, UUID>, JpaSpecificationExecutor<LabOrder> {

    Optional<LabOrder> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<LabOrder> findByTenantIdAndHospitalIdAndClinicalOrderId(UUID t, UUID h, UUID clinicalOrderId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from LabOrder o where o.id = :id and o.tenantId = :t and o.hospitalId = :h")
    Optional<LabOrder> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    /**
     * Links open orders of a service that arrived before its test was configured (results not yet entered).
     * Returns how many orders were linked.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update LabOrder o set o.testDefinition = :definition
            where o.tenantId = :t and o.hospitalId = :h and o.serviceId = :serviceId and o.testDefinition is null
              and o.status in (com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus.ORDERED,
                               com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus.SAMPLE_COLLECTED,
                               com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus.RECEIVED)""")
    int linkUnconfigured(@Param("t") UUID t, @Param("h") UUID h, @Param("serviceId") UUID serviceId,
                         @Param("definition") com.tattvamedha.moms.laboratory.entity.LabTestDefinition definition);
}
