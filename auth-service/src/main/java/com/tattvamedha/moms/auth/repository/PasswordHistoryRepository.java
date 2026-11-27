package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.PasswordHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordHistoryRepository extends JpaRepository<PasswordHistory, UUID> {
    List<PasswordHistory> findByUserAccountIdOrderByChangedAtDesc(UUID userAccountId);
}
