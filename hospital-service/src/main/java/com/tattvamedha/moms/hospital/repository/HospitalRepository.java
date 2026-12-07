package com.tattvamedha.moms.hospital.repository;
import com.tattvamedha.moms.hospital.entity.Hospital;import org.springframework.data.jpa.repository.*;import java.util.*;
public interface HospitalRepository extends JpaRepository<Hospital,UUID>,JpaSpecificationExecutor<Hospital>{
 boolean existsByTenantIdAndHospitalCodeIgnoreCase(UUID tenantId,String code);Optional<Hospital> findByIdAndDeletedFalse(UUID id);
 List<Hospital> findAllByTenantIdAndDeletedFalse(UUID tenantId);
}