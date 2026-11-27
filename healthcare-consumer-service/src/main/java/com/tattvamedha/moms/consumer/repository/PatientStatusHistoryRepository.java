package com.tattvamedha.moms.consumer.repository;

import com.tattvamedha.moms.consumer.entity.PatientStatusHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientStatusHistoryRepository extends JpaRepository<PatientStatusHistory, UUID> {
    List<PatientStatusHistory> findByTenantIdAndPatientIdOrderByChangedAtDesc(UUID tenantId, UUID patientId);
}
