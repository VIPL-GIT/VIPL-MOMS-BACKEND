package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.StaffAuthorityGrant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffAuthorityGrantRepository extends JpaRepository<StaffAuthorityGrant, UUID> {
    List<StaffAuthorityGrant> findAllByUserAccountId(UUID userAccountId);
    List<StaffAuthorityGrant> findAllByUserAccountIdOrderByAuthorityCodeAsc(UUID userAccountId);
    Optional<StaffAuthorityGrant> findByIdAndUserAccountId(UUID id, UUID userAccountId);
    boolean existsByUserAccountIdAndAuthorityCode(UUID userAccountId, String authorityCode);
    void deleteAllByUserAccountId(UUID userAccountId);
}
