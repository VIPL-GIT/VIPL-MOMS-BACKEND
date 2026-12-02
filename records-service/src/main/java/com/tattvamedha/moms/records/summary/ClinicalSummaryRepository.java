package com.tattvamedha.moms.records.summary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ClinicalSummaryRepository extends JpaRepository<ClinicalSummary, UUID>, JpaSpecificationExecutor<ClinicalSummary> {

    Optional<ClinicalSummary> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<ClinicalSummary> findBySourceTypeAndSourceIdOrderByVersionNumberDesc(String sourceType, UUID sourceId);

    Optional<ClinicalSummary> findBySourceTypeAndSourceIdAndStatus(String sourceType, UUID sourceId, String status);

    List<ClinicalSummary> findByTenantIdAndPatientIdInAndStatusOrderByPeriodStartDesc(UUID tenantId, List<UUID> patientIds, String status);
}
