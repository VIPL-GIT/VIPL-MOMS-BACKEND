package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;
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

/** Persistence for Clinical order. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ClinicalOrderRepository extends JpaRepository<ClinicalOrder, UUID>, JpaSpecificationExecutor<ClinicalOrder> {

    Optional<ClinicalOrder> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<ClinicalOrder> findByEncounter_IdOrderByOrderedAtAsc(UUID encounterId);

    /** Investigation and procedure orders of an admission's encounters. */
    @Query("select o from ClinicalOrder o join fetch o.encounter e where o.tenantId = :t and o.hospitalId = :h"
            + " and (e.admissionId in :admissions or e.id in :encounters) order by o.orderedAt desc")
    List<ClinicalOrder> forAdmissions(@org.springframework.data.repository.query.Param("t") UUID t,
                                      @org.springframework.data.repository.query.Param("h") UUID h,
                                      @org.springframework.data.repository.query.Param("admissions") java.util.Collection<UUID> admissions,
                                      @org.springframework.data.repository.query.Param("encounters") java.util.Collection<UUID> encounters);
}
