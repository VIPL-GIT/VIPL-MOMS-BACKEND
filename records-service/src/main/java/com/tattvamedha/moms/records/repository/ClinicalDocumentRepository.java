package com.tattvamedha.moms.records.repository;

import com.tattvamedha.moms.records.entity.ClinicalDocument;
import com.tattvamedha.moms.records.entity.enums.DocumentSource;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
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

/** Persistence for Clinical document. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ClinicalDocumentRepository extends JpaRepository<ClinicalDocument, UUID>, JpaSpecificationExecutor<ClinicalDocument> {

    Optional<ClinicalDocument> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}
