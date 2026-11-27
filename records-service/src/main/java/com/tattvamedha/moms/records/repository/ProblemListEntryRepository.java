package com.tattvamedha.moms.records.repository;

import com.tattvamedha.moms.records.entity.ProblemListEntry;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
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

/** Persistence for Problem. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ProblemListEntryRepository extends JpaRepository<ProblemListEntry, UUID>, JpaSpecificationExecutor<ProblemListEntry> {

    Optional<ProblemListEntry> findByIdAndTenantId(UUID id, UUID tenantId);
}
