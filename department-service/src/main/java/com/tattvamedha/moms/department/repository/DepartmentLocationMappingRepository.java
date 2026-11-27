package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentLocationMapping;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentLocationMappingRepository extends JpaRepository<DepartmentLocationMapping, UUID> {
    List<DepartmentLocationMapping> findAllByDepartmentIdOrderByLocationNameAsc(UUID departmentId);
    Optional<DepartmentLocationMapping> findByIdAndDepartmentId(UUID id, UUID departmentId);
    Optional<DepartmentLocationMapping> findByDepartmentIdAndServiceLocationId(UUID departmentId, UUID serviceLocationId);

    /** Mappings (active or not) that point at a hospital-service location; used before that location is deleted. */
    long countByServiceLocationId(UUID serviceLocationId);
}
