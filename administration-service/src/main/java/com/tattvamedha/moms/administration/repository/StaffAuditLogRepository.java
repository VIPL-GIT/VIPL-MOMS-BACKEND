package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffAuditLog;
import java.util.List; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffAuditLogRepository extends JpaRepository<StaffAuditLog,UUID> { List<StaffAuditLog> findTop200ByStaffIdOrderByCreatedAtDesc(UUID staffId);  org.springframework.data.domain.Page<StaffAuditLog> findByStaffId(UUID staffId, org.springframework.data.domain.Pageable pageable);
}
