package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.AdmissionProblem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AdmissionProblemRepository extends JpaRepository<AdmissionProblem, UUID> {

    List<AdmissionProblem> findByTenantIdAndHospitalIdAndAdmissionIdOrderByRecordedAtAsc(UUID tenantId, UUID hospitalId, UUID admissionId);

    Optional<AdmissionProblem> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    @Query("SELECT p FROM AdmissionProblem p WHERE p.tenantId = ?1 AND p.hospitalId = ?2 AND p.admissionId = ?3 AND p.classification = 'PRIMARY' AND p.status = 'ACTIVE'")
    Optional<AdmissionProblem> activePrimary(UUID tenantId, UUID hospitalId, UUID admissionId);
}
