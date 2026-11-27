package com.tattvamedha.moms.administration.repository;

import com.tattvamedha.moms.administration.entity.StaffApplicationAccess;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffApplicationAccessRepository extends JpaRepository<StaffApplicationAccess, UUID> {
    Optional<StaffApplicationAccess> findByStaffId(UUID staffId);
}
