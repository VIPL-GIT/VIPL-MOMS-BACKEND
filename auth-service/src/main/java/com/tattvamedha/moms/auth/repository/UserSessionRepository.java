package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.UserSession;
import com.tattvamedha.moms.auth.entity.enums.SessionStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
    List<UserSession> findAllByUserAccountIdAndStatus(UUID userAccountId, SessionStatus status);
    List<UserSession> findAllByUserAccountIdAndDeviceHashAndStatus(
            UUID userAccountId, String deviceHash, SessionStatus status);
    List<UserSession> findAllByUserAccountIdOrderByAuthenticatedAtDesc(UUID userAccountId);
    List<UserSession> findAllByUserAccountIdAndStatusOrderByAuthenticatedAtDesc(UUID userAccountId, SessionStatus status);
    Optional<UserSession> findByIdAndUserAccountId(UUID id, UUID userAccountId);
    Optional<UserSession> findFirstByUserAccountIdAndStatusOrderByAuthenticatedAtAsc(UUID userAccountId, SessionStatus status);
    long countByUserAccountIdAndStatus(UUID userAccountId, SessionStatus status);
    List<UserSession> findAllByStatusAndExpiresAtBefore(SessionStatus status, Instant expiresAt);
}
