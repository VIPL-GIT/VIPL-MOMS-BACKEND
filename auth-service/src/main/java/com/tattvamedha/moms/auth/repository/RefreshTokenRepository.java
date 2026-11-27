package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.RefreshToken;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for RefreshToken. */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);
    List<RefreshToken> findAllByTokenFamilyId(UUID tokenFamilyId);
    List<RefreshToken> findAllBySessionId(UUID sessionId);
}
