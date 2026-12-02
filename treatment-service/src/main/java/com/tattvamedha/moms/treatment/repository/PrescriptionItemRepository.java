package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.enums.Route;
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
public interface PrescriptionItemRepository extends JpaRepository<PrescriptionItem, UUID>, JpaSpecificationExecutor<PrescriptionItem> {

    Optional<PrescriptionItem> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<PrescriptionItem> findByPrescription_IdOrderByCreatedAtAsc(UUID prescriptionId);

    /**
     * Medicine lines of the given inpatient encounters (and admitting consultations) that are not cancelled, with
     * their prescription and encounter, for the nursing queue.
     */
    @org.springframework.data.jpa.repository.Query("select i from PrescriptionItem i join fetch i.prescription p join fetch p.encounter e"
            + " where i.tenantId = :t and i.hospitalId = :h"
            + " and (e.admissionId in :admissions or e.id in :encounters)"
            + " and p.status <> com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus.CANCELLED")
    List<PrescriptionItem> forAdmissions(@org.springframework.data.repository.query.Param("t") UUID t,
                                         @org.springframework.data.repository.query.Param("h") UUID h,
                                         @org.springframework.data.repository.query.Param("admissions") java.util.Collection<UUID> admissions,
                                         @org.springframework.data.repository.query.Param("encounters") java.util.Collection<UUID> encounters);

    /** Every medicine line of an admission's encounters, cancelled prescriptions included (doctor's status view). */
    @org.springframework.data.jpa.repository.Query("select i from PrescriptionItem i join fetch i.prescription p join fetch p.encounter e"
            + " where i.tenantId = :t and i.hospitalId = :h and (e.admissionId in :admissions or e.id in :encounters)"
            + " order by p.issuedAt desc, i.createdAt asc")
    List<PrescriptionItem> allForAdmissions(@org.springframework.data.repository.query.Param("t") UUID t,
                                            @org.springframework.data.repository.query.Param("h") UUID h,
                                            @org.springframework.data.repository.query.Param("admissions") java.util.Collection<UUID> admissions,
                                            @org.springframework.data.repository.query.Param("encounters") java.util.Collection<UUID> encounters);
}
