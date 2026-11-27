package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.LoginAttempt;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for LoginAttempt. */
public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, UUID> {
    List<LoginAttempt> findTop50ByUserAccountIdOrderByAttemptedAtDesc(UUID userAccountId);
    org.springframework.data.domain.Page<LoginAttempt> findByUserAccountId(UUID userAccountId, org.springframework.data.domain.Pageable pageable);
}
