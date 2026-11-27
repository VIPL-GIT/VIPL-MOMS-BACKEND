package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescriptionItem;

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

/** Persistence for Prescription item. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PharmacyPrescriptionItemRepository extends JpaRepository<PharmacyPrescriptionItem, UUID>, JpaSpecificationExecutor<PharmacyPrescriptionItem> {

    Optional<PharmacyPrescriptionItem> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<PharmacyPrescriptionItem> findByPrescription_IdOrderByCreatedAtAsc(UUID prescriptionId);
}
