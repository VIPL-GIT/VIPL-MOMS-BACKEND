package com.tattvamedha.moms.laboratory.repository;

import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.SpecimenType;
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

/** Persistence for Lab test. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface LabTestDefinitionRepository extends JpaRepository<LabTestDefinition, UUID>, JpaSpecificationExecutor<LabTestDefinition> {

    Optional<LabTestDefinition> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCase(UUID tenantId, UUID hospitalId, String code);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String code, UUID id);
    Optional<LabTestDefinition> findFirstByTenantIdAndHospitalIdAndServiceIdAndStatus(UUID t, UUID h, UUID serviceId, com.tattvamedha.moms.laboratory.entity.enums.MasterStatus status);
}
