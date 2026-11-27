package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentStatusHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentStatusHistoryRepository extends JpaRepository<DepartmentStatusHistory, UUID> {
    List<DepartmentStatusHistory> findAllByDepartmentIdOrderByCreatedAtDesc(UUID departmentId);
 org.springframework.data.domain.Page<DepartmentStatusHistory> findByDepartmentId(UUID departmentId, org.springframework.data.domain.Pageable pageable);
}
