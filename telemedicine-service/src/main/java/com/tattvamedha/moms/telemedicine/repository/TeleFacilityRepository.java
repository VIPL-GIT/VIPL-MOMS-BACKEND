package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeleFacilityRepository extends JpaRepository<TeleFacility, UUID> {

    List<TeleFacility> findByTenantIdOrderByFacilityLevelAscHospitalNameAsc(UUID tenantId);

    Optional<TeleFacility> findByTenantIdAndHospitalId(UUID tenantId, UUID hospitalId);

    long countByTenantIdAndParentHospitalIdAndActiveTrue(UUID tenantId, UUID parentHospitalId);
}
