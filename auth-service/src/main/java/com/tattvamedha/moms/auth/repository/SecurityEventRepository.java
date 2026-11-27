package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.SecurityEvent;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for SecurityEvent. */
public interface SecurityEventRepository extends JpaRepository<SecurityEvent, UUID> {
    List<SecurityEvent> findTop100ByUserAccountIdOrderByOccurredAtDesc(UUID userAccountId);
    org.springframework.data.domain.Page<SecurityEvent> findByUserAccountId(UUID userAccountId, org.springframework.data.domain.Pageable pageable);
}
