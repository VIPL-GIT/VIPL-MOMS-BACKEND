package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;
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

/** Persistence for Prescription. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PharmacyPrescriptionRepository extends JpaRepository<PharmacyPrescription, UUID>, JpaSpecificationExecutor<PharmacyPrescription> {

    Optional<PharmacyPrescription> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<PharmacyPrescription> findByTenantIdAndHospitalIdAndPrescriptionId(UUID t, UUID h, UUID prescriptionId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PharmacyPrescription p where p.id = :id and p.tenantId = :t and p.hospitalId = :h")
    Optional<PharmacyPrescription> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
}
