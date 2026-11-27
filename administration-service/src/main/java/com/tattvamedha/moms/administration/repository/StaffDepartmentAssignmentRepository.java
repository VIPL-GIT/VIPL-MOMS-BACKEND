package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffDepartmentAssignment;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffDepartmentAssignmentRepository extends JpaRepository<StaffDepartmentAssignment,UUID> {
    List<StaffDepartmentAssignment> findAllByStaffIdOrderByPrimaryAssignmentDescStartDateDesc(UUID staffId);
    Optional<StaffDepartmentAssignment> findByIdAndStaffId(UUID id,UUID staffId);
    boolean existsByStaffIdAndDepartmentIdAndActiveTrue(UUID staffId,UUID departmentId);
    List<StaffDepartmentAssignment> findAllByStaffIdAndActiveTrue(UUID staffId);
}
