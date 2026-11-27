package com.tattvamedha.moms.administration.repository;

import com.tattvamedha.moms.administration.entity.StaffModulePermission;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffModulePermissionRepository extends JpaRepository<StaffModulePermission, UUID> {
    List<StaffModulePermission> findAllByStaffIdOrderByModuleCodeAsc(UUID staffId);
    Optional<StaffModulePermission> findByStaffIdAndModuleCode(UUID staffId, String moduleCode);
    boolean existsByStaffIdAndModuleCode(UUID staffId, String moduleCode);
    void deleteAllByStaffId(UUID staffId);
}
