package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.ContactChangeChallenge;
import com.tattvamedha.moms.auth.entity.enums.ContactChangeStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactChangeChallengeRepository extends JpaRepository<ContactChangeChallenge, UUID> {
    List<ContactChangeChallenge> findAllByUserAccountIdAndStatus(UUID userId, ContactChangeStatus status);
}
