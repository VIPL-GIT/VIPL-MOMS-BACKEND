package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.PatientConsent;
import com.tattvamedha.moms.consumer.entity.enums.ConsentStatus;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;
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

/** Persistence for Patient consent. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PatientConsentRepository extends JpaRepository<PatientConsent, UUID>, JpaSpecificationExecutor<PatientConsent> {

    Optional<PatientConsent> findByIdAndTenantId(UUID id, UUID tenantId);
    List<PatientConsent> findByTenantIdAndPatient_IdOrderByGrantedAtDesc(UUID tenantId, UUID patientId);
}
