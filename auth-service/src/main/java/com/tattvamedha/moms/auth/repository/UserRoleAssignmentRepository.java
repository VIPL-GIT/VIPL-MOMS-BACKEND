package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.*;
import java.util.Collection;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for UserRoleAssignment. */
public interface UserRoleAssignmentRepository extends JpaRepository<UserRoleAssignment, UUID> {
    List<UserRoleAssignment> findAllByUserAccountId(UUID userAccountId);
    List<UserRoleAssignment> findAllByUserAccountIdAndRoleIdAndStatus(UUID userAccountId, UUID roleId, AssignmentStatus status);
    long countByRoleIdAndStatus(UUID roleId, AssignmentStatus status);
    boolean existsByUserAccountIdAndRoleIdAndStatus(UUID userAccountId, UUID roleId, AssignmentStatus status);
}
