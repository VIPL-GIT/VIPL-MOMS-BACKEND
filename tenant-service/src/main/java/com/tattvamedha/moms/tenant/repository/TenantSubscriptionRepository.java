package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, UUID> {
 List<TenantSubscription> findAllByTenantIdOrderByStartsOnDesc(UUID tenantId);
 Optional<TenantSubscription> findFirstByTenantIdOrderByStartsOnDesc(UUID tenantId);
}