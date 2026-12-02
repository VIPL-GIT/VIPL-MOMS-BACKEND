package com.tattvamedha.moms.billing.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.tattvamedha.moms.billing.entity.BillingAccount;

/** Persistence for billing accounts. All lookups are scope-qualified. */
public interface BillingAccountRepository extends JpaRepository<BillingAccount, UUID>, JpaSpecificationExecutor<BillingAccount> {

    Optional<BillingAccount> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    Optional<BillingAccount> findByTenantIdAndHospitalIdAndVisitKey(UUID tenantId, UUID hospitalId, String visitKey);

    @Query("select a from BillingAccount a where a.tenantId = :t and a.hospitalId = :h and a.encounterId = :e and a.status <> 'MERGED' order by a.openedAt")
    List<BillingAccount> forEncounter(@Param("t") UUID t, @Param("h") UUID h, @Param("e") UUID encounterId);

    @Query("select a from BillingAccount a where a.tenantId = :t and a.hospitalId = :h and a.admissionId = :ad and a.status <> 'MERGED'")
    Optional<BillingAccount> forAdmission(@Param("t") UUID t, @Param("h") UUID h, @Param("ad") UUID admissionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from BillingAccount a where a.id = :id and a.tenantId = :t and a.hospitalId = :h")
    Optional<BillingAccount> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    /** IPD accounts whose room charges may still change (scheduler). */
    @Query("select a from BillingAccount a where a.accountType = 'IPD' and a.status = 'OPEN'")
    List<BillingAccount> openInpatientAccounts();
}
