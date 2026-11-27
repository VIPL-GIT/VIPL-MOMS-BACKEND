package com.tattvamedha.moms.administration.repository;

import com.tattvamedha.moms.administration.entity.StaffAccessRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffAccessRoleRepository extends JpaRepository<StaffAccessRole, UUID> {
    List<StaffAccessRole> findAllByStaffIdOrderByPrimaryRoleDescRoleCodeAsc(UUID staffId);
    void deleteAllByStaffId(UUID staffId);
}
