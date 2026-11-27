package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.PermissionDelegationRule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PermissionDelegationRuleRepository extends JpaRepository<PermissionDelegationRule, UUID> {

    @Query("select d from PermissionDelegationRule d where d.tenantId is null")
    List<PermissionDelegationRule> findPlatformRules();

    List<PermissionDelegationRule> findAllByTenantId(UUID tenantId);
}
