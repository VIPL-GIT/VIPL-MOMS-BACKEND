package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffShiftAssignment;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffShiftAssignmentRepository extends JpaRepository<StaffShiftAssignment,UUID> {
 List<StaffShiftAssignment> findAllByStaffIdOrderByDayOfWeekAscStartTimeAsc(UUID staffId);
 Optional<StaffShiftAssignment> findByIdAndStaffId(UUID id,UUID staffId);
}
