package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentServiceMapping;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentServiceMappingRepository extends JpaRepository<DepartmentServiceMapping, UUID> {
    List<DepartmentServiceMapping> findAllByDepartmentIdOrderByServiceNameAsc(UUID departmentId);
    Optional<DepartmentServiceMapping> findByIdAndDepartmentId(UUID id, UUID departmentId);
    Optional<DepartmentServiceMapping> findByDepartmentIdAndHealthcareServiceId(UUID departmentId, UUID healthcareServiceId);

    /** Mappings (active or not) to a catalogue service; checked before that service is deleted. */
    long countByHealthcareServiceId(UUID healthcareServiceId);
}
