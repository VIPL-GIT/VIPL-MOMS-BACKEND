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
import com.tattvamedha.moms.billing.entity.TaxRule;

public interface TaxRuleRepository extends JpaRepository<TaxRule, UUID> {

    /** Active rules for a category visible to a hospital: its own, its tenant's and the platform defaults. */
    @Query("select r from TaxRule r where r.chargeCategory = :c and r.status = 'ACTIVE' and (r.tenantId is null or (r.tenantId = :t and (r.hospitalId is null or r.hospitalId = :h)))")
    List<TaxRule> visible(@Param("t") UUID t, @Param("h") UUID h, @Param("c") String category);

    @Query("select r from TaxRule r where r.tenantId is null or (r.tenantId = :t and (r.hospitalId is null or r.hospitalId = :h)) order by r.chargeCategory, r.effectiveFrom")
    List<TaxRule> allVisible(@Param("t") UUID t, @Param("h") UUID h);
}
