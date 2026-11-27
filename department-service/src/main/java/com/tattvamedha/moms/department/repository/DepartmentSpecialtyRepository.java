package com.tattvamedha.moms.department.repository;

import com.tattvamedha.moms.department.entity.DepartmentSpecialty;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentSpecialtyRepository extends JpaRepository<DepartmentSpecialty, UUID> {
    List<DepartmentSpecialty> findAllByDepartmentIdOrderBySpecialtyNameAsc(UUID departmentId);
    Optional<DepartmentSpecialty> findByIdAndDepartmentId(UUID id, UUID departmentId);
    Optional<DepartmentSpecialty> findByDepartmentIdAndSpecialtyCodeIgnoreCase(UUID departmentId, String specialtyCode);
}
