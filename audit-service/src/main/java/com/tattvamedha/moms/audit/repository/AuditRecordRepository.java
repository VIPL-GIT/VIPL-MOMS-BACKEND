package com.tattvamedha.moms.audit.repository;

import com.tattvamedha.moms.audit.entity.AuditRecord;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;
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

/** Persistence for Audit record. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface AuditRecordRepository extends JpaRepository<AuditRecord, UUID>, JpaSpecificationExecutor<AuditRecord> {

    Optional<AuditRecord> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByEventId(UUID eventId);
}
