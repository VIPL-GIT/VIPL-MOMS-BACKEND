package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffQualification;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffQualificationRepository extends JpaRepository<StaffQualification,UUID> {
 List<StaffQualification> findAllByStaffIdOrderByCompletedYearDescDegreeNameAsc(UUID staffId);
 Optional<StaffQualification> findByIdAndStaffId(UUID id,UUID staffId);
}
