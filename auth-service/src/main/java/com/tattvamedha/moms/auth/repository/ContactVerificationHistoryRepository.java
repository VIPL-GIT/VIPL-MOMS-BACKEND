package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.ContactVerificationHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactVerificationHistoryRepository extends JpaRepository<ContactVerificationHistory, UUID> {
    List<ContactVerificationHistory> findTop100ByUserAccountIdOrderByVerifiedAtDesc(UUID userId);
}
