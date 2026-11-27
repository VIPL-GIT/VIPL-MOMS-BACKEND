package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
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

/** Persistence for Encounter. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface EncounterRepository extends JpaRepository<Encounter, UUID>, JpaSpecificationExecutor<Encounter> {

    Optional<Encounter> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<Encounter> findByTenantIdAndHospitalIdAndAdmissionId(UUID tenantId, UUID hospitalId, UUID admissionId);
    Optional<Encounter> findFirstByTenantIdAndHospitalIdAndAppointmentIdAndStatusNot(UUID t, UUID h, UUID appointmentId, com.tattvamedha.moms.treatment.entity.enums.EncounterStatus status);
}
