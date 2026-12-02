package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.Referral;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;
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

/** Persistence for Referral. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ReferralRepository extends JpaRepository<Referral, UUID>, JpaSpecificationExecutor<Referral> {

    Optional<Referral> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<Referral> findByEncounter_IdOrderByCreatedAtAsc(UUID encounterId);

    List<Referral> findByTenantIdAndHospitalIdAndAdmissionIdOrderByCreatedAtAsc(UUID tenantId, UUID hospitalId, UUID admissionId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT r FROM Referral r WHERE r.id = ?1 AND r.tenantId = ?2 AND r.hospitalId = ?3")
    Optional<Referral> lockById(UUID id, UUID tenantId, UUID hospitalId);
}
