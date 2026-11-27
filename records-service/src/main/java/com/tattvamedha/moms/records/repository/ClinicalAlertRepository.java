package com.tattvamedha.moms.records.repository;

import com.tattvamedha.moms.records.entity.ClinicalAlert;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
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

/** Persistence for Clinical alert. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ClinicalAlertRepository extends JpaRepository<ClinicalAlert, UUID>, JpaSpecificationExecutor<ClinicalAlert> {

    Optional<ClinicalAlert> findByIdAndTenantId(UUID id, UUID tenantId);
}
