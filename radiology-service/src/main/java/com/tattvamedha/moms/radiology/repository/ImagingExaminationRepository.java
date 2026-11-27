package com.tattvamedha.moms.radiology.repository;

import com.tattvamedha.moms.radiology.entity.ImagingExamination;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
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

/** Persistence for Imaging examination. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ImagingExaminationRepository extends JpaRepository<ImagingExamination, UUID>, JpaSpecificationExecutor<ImagingExamination> {

    Optional<ImagingExamination> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCase(UUID tenantId, UUID hospitalId, String code);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String code, UUID id);
    Optional<ImagingExamination> findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(UUID t, UUID h, UUID serviceId, com.tattvamedha.moms.radiology.entity.enums.MasterStatus status);
}
