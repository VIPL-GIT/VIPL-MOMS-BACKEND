package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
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

/** Persistence for Ward. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface WardRepository extends JpaRepository<Ward, UUID>, JpaSpecificationExecutor<Ward> {

    Optional<Ward> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<Ward> findByTenantIdAndHospitalIdAndStatusOrderByNameAsc(UUID tenantId, UUID hospitalId,
                                                                  com.tattvamedha.moms.admission.entity.enums.WardStatus status);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCase(UUID tenantId, UUID hospitalId, String code);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String code, UUID id);
}
