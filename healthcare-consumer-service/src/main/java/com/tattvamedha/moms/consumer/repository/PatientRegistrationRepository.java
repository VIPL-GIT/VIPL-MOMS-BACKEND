package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.PatientRegistration;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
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

/** Persistence for Patient registration. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PatientRegistrationRepository extends JpaRepository<PatientRegistration, UUID>, JpaSpecificationExecutor<PatientRegistration> {

    Optional<PatientRegistration> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<PatientRegistration> findByTenantIdAndHospitalIdAndPatient_Id(UUID tenantId, UUID hospitalId, UUID patientId);
    java.util.List<PatientRegistration> findByTenantIdAndPatient_Id(UUID tenantId, UUID patientId);
    boolean existsByTenantIdAndHospitalIdAndPatient_Id(UUID tenantId, UUID hospitalId, UUID patientId);
    Optional<PatientRegistration> findByTenantIdAndHospitalIdAndMrn(UUID tenantId, UUID hospitalId, String mrn);

    /** Patient list: registrations with their patient in one query (no per-row lazy load). */
    @Override
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "patient")
    org.springframework.data.domain.Page<PatientRegistration> findAll(
            org.springframework.data.jpa.domain.Specification<PatientRegistration> spec,
            org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "patient")
    java.util.List<PatientRegistration> findByIdIn(java.util.Collection<UUID> ids);
}
