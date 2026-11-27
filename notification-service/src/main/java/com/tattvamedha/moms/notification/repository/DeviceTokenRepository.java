package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.DeviceToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, UUID> {

    Optional<DeviceToken> findByTokenHash(String tokenHash);

    List<DeviceToken> findByUserIdAndStatusOrderByLastSeenAtDesc(UUID userId, String status);

    /**
     * Devices that may receive a push for (tenant, hospital). Patient devices belong to the patient and receive their
     * own notifications from any hospital of the organisation; staff and web devices only receive pushes for the
     * tenant and hospital they signed in under (no cross-hospital leakage).
     */
    @Query("""
            select t from DeviceToken t where t.userId = :userId and t.status = 'ACTIVE'
              and ((t.app = 'PATIENT' and (t.tenantId is null or :tenantId is null or t.tenantId = :tenantId))
                or (t.app <> 'PATIENT' and t.tenantId = :tenantId and (:hospitalId is null or t.hospitalId = :hospitalId)))
            """)
    List<DeviceToken> findDeliverable(@Param("userId") UUID userId, @Param("tenantId") UUID tenantId,
                                      @Param("hospitalId") UUID hospitalId);

    @Modifying
    @Query("update DeviceToken t set t.status = 'REVOKED', t.revokedAt = :now, t.revokedReason = :reason, t.updatedAt = :now"
            + " where t.userId = :userId and t.status = 'ACTIVE'")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("reason") String reason, @Param("now") Instant now);

    /** "Log out other devices": everything except the devices registered by the session that stays signed in. */
    @Modifying
    @Query("update DeviceToken t set t.status = 'REVOKED', t.revokedAt = :now, t.revokedReason = :reason, t.updatedAt = :now"
            + " where t.userId = :userId and t.status = 'ACTIVE' and (t.sessionId is null or t.sessionId <> :keep)")
    int revokeAllForUserExcept(@Param("userId") UUID userId, @Param("keep") UUID keep, @Param("reason") String reason,
                               @Param("now") Instant now);

    /** One session signed out or revoked from the devices list. */
    @Modifying
    @Query("update DeviceToken t set t.status = 'REVOKED', t.revokedAt = :now, t.revokedReason = :reason, t.updatedAt = :now"
            + " where t.userId = :userId and t.status = 'ACTIVE' and t.sessionId = :session")
    int revokeForSession(@Param("userId") UUID userId, @Param("session") UUID session, @Param("reason") String reason,
                         @Param("now") Instant now);
}
