package com.tattvamedha.moms.records.repository;

import com.tattvamedha.moms.records.entity.PatientAllergy;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
import com.tattvamedha.moms.records.entity.enums.Verification;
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

/** Persistence for Allergy. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PatientAllergyRepository extends JpaRepository<PatientAllergy, UUID>, JpaSpecificationExecutor<PatientAllergy> {

    Optional<PatientAllergy> findByIdAndTenantId(UUID id, UUID tenantId);
    List<PatientAllergy> findByTenantIdAndPatientIdAndStatus(UUID tenantId, UUID patientId, com.tattvamedha.moms.records.entity.enums.RecordStatus status);
}
