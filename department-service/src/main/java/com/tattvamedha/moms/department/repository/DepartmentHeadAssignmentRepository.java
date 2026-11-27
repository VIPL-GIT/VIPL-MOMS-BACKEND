package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentHeadAssignment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentHeadAssignmentRepository extends JpaRepository<DepartmentHeadAssignment, UUID> {
    List<DepartmentHeadAssignment> findAllByDepartmentIdOrderByStartedOnDescCreatedAtDesc(UUID departmentId);
    Optional<DepartmentHeadAssignment> findFirstByDepartmentIdAndActiveTrueOrderByStartedOnDescCreatedAtDesc(UUID departmentId);
}
