package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.DoctorRound;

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

/** Persistence for Doctor round. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DoctorRoundRepository extends JpaRepository<DoctorRound, UUID>, JpaSpecificationExecutor<DoctorRound> {

    Optional<DoctorRound> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<DoctorRound> findByAdmission_IdOrderByRoundAtDesc(UUID admissionId);

    /** Rounds written down for this doctor by someone else that the doctor has not confirmed yet. */
    List<DoctorRound> findByTenantIdAndHospitalIdAndDoctorIdAndRecordedOnBehalfTrueAndConfirmedAtIsNullOrderByRoundAtAsc(
            UUID tenantId, UUID hospitalId, UUID doctorId);

    /** The latest round of each admission. */
    @Query("select r from DoctorRound r where r.admission.id in :ids and r.roundAt = "
            + "(select max(r2.roundAt) from DoctorRound r2 where r2.admission = r.admission)")
    List<DoctorRound> latestFor(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> admissionIds);

    @Query("select r.admission.id, count(r) from DoctorRound r where r.admission.id in :ids and r.recordedOnBehalf = true"
            + " and r.confirmedAt is null group by r.admission.id")
    List<Object[]> awaitingConfirmationCounts(@org.springframework.data.repository.query.Param("ids") java.util.Collection<UUID> admissionIds);
}
