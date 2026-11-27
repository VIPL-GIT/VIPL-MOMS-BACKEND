package com.tattvamedha.moms.integration.repository;

import com.tattvamedha.moms.integration.entity.WebhookDelivery;
import com.tattvamedha.moms.integration.entity.enums.DeliveryStatus;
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

/** Persistence for Webhook delivery. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, UUID>, JpaSpecificationExecutor<WebhookDelivery> {

    Optional<WebhookDelivery> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Query(value = "select * from webhook_deliveries where status = 'PENDING' and next_attempt_at <= now() order by next_attempt_at limit 20 for update skip locked", nativeQuery = true)
    List<WebhookDelivery> lockDue();
}
