package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.enums.AdmissionSource;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.AdmissionType;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;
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

/** Persistence for Admission. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface AdmissionRepository extends JpaRepository<Admission, UUID>, JpaSpecificationExecutor<Admission> {

    Optional<Admission> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Admission a where a.id = :id and a.tenantId = :t and a.hospitalId = :h")
    Optional<Admission> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
    boolean existsByTenantIdAndHospitalIdAndPatientIdAndStatusIn(UUID t, UUID h, UUID patientId, java.util.Collection<com.tattvamedha.moms.admission.entity.enums.AdmissionStatus> statuses);
    /** Active patients of the given wards (the nursing worklist), current bed loaded for display. */
    @Query("select a from Admission a left join fetch a.currentBed left join fetch a.ward w where a.tenantId = :t and a.hospitalId = :h"
            + " and w.id in :wards and a.status in :statuses order by w.name, a.patientName")
    List<Admission> inWards(@Param("t") UUID t, @Param("h") UUID h, @Param("wards") java.util.Collection<UUID> wards,
                            @Param("statuses") java.util.Collection<com.tattvamedha.moms.admission.entity.enums.AdmissionStatus> statuses);

    List<Admission> findByStatusIn(java.util.Collection<com.tattvamedha.moms.admission.entity.enums.AdmissionStatus> statuses);
}
