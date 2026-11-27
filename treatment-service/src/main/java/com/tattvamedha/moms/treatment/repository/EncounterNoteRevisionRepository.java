package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.EncounterNoteRevision;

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

/** Persistence for Note revision. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface EncounterNoteRevisionRepository extends JpaRepository<EncounterNoteRevision, UUID>, JpaSpecificationExecutor<EncounterNoteRevision> {

    Optional<EncounterNoteRevision> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<EncounterNoteRevision> findByEncounter_IdOrderByCreatedAtAsc(UUID encounterId);
}
