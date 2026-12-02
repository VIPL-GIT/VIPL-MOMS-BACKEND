package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.ConsultationPolicy;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsultationPolicyRepository extends JpaRepository<ConsultationPolicy, UUID> {

    Optional<ConsultationPolicy> findByTenantIdAndHospitalId(UUID tenantId, UUID hospitalId);
}
