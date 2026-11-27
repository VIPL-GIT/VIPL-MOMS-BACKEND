package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.Department;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DepartmentRepository extends JpaRepository<Department, UUID>, JpaSpecificationExecutor<Department> {
    Optional<Department> findByIdAndDeletedFalse(UUID id);
    boolean existsByHospitalIdAndDepartmentCodeIgnoreCaseAndDeletedFalse(UUID hospitalId, String departmentCode);
    boolean existsByHospitalIdAndDepartmentCodeIgnoreCaseAndIdNotAndDeletedFalse(UUID hospitalId, String departmentCode, UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select d from Department d where d.id = :id and d.deleted = false")
    java.util.Optional<Department> lockForDelete(@org.springframework.data.repository.query.Param("id") java.util.UUID id);

    boolean existsByParentDepartmentId(java.util.UUID parentDepartmentId);
}
