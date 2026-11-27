package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.PatientMerge;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientMergeRepository extends JpaRepository<PatientMerge, UUID> {
    List<PatientMerge> findByTenantIdAndSurvivorPatientIdOrderByMergedAtDesc(UUID tenantId, UUID survivorPatientId);
    List<PatientMerge> findByTenantIdAndSourcePatientId(UUID tenantId, UUID sourcePatientId);
}
