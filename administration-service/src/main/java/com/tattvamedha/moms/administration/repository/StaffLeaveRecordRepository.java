package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffLeaveRecord;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffLeaveRecordRepository extends JpaRepository<StaffLeaveRecord,UUID> {
 List<StaffLeaveRecord> findAllByStaffIdOrderByFromDateDesc(UUID staffId);
 Optional<StaffLeaveRecord> findByIdAndStaffId(UUID id,UUID staffId);

 org.springframework.data.domain.Page<StaffLeaveRecord> findByStaffId(UUID staffId, org.springframework.data.domain.Pageable pageable);
}
