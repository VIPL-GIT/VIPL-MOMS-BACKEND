package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffHospitalAssignment;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffHospitalAssignmentRepository extends JpaRepository<StaffHospitalAssignment,UUID> {
    List<StaffHospitalAssignment> findAllByStaffIdOrderByPrimaryAssignmentDescStartDateDesc(UUID staffId);
    Optional<StaffHospitalAssignment> findByIdAndStaffId(UUID id,UUID staffId);
    Optional<StaffHospitalAssignment> findFirstByStaffIdAndHospitalIdAndActiveTrue(UUID staffId,UUID hospitalId);
    boolean existsByStaffIdAndHospitalIdAndActiveTrue(UUID staffId,UUID hospitalId);
    List<StaffHospitalAssignment> findAllByStaffIdAndActiveTrue(UUID staffId);
}
