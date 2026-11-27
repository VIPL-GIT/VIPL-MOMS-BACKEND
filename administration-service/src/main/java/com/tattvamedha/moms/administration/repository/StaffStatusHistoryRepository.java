package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffStatusHistory;
import java.util.List; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffStatusHistoryRepository extends JpaRepository<StaffStatusHistory,UUID> { List<StaffStatusHistory> findAllByStaffIdOrderByCreatedAtDesc(UUID staffId);  org.springframework.data.domain.Page<StaffStatusHistory> findByStaffId(UUID staffId, org.springframework.data.domain.Pageable pageable);
}
