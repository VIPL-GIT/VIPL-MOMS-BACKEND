package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentAuditLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentAuditLogRepository extends JpaRepository<DepartmentAuditLog, UUID> {
    List<DepartmentAuditLog> findTop200ByDepartmentIdOrderByCreatedAtDesc(UUID departmentId);
 org.springframework.data.domain.Page<DepartmentAuditLog> findByDepartmentId(UUID departmentId, org.springframework.data.domain.Pageable pageable);
}
