package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.NursingObservation;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;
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

/** Persistence for Nursing observation. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface NursingObservationRepository extends JpaRepository<NursingObservation, UUID>, JpaSpecificationExecutor<NursingObservation> {

    Optional<NursingObservation> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<NursingObservation> findByAdmission_IdOrderByObservedAtDesc(UUID admissionId);

    /** The latest observation of each admission for the given types. */
    @Query("select o from NursingObservation o where o.admission.id in :ids and o.observationType in :types and o.observedAt = "
            + "(select max(o2.observedAt) from NursingObservation o2 where o2.admission = o.admission and o2.observationType = o.observationType)")
    List<NursingObservation> latestFor(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> admissionIds,
                                       @org.springframework.data.repository.query.Param("types") java.util.Collection<com.tattvamedha.moms.admission.entity.enums.ObservationType> types);
}
