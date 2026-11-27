package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.NotificationPreference;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {
    List<NotificationPreference> findByUserIdOrderByNotificationTypeAscChannelAsc(UUID userId);

    @Query("""
            select p from NotificationPreference p
            where p.userId = :userId and p.channel = :channel
              and (p.notificationType = :type or p.notificationType is null)
              and (p.tenantId = :tenantId or p.tenantId is null)
              and (p.hospitalId = :hospitalId or p.hospitalId is null)
            order by
              case when p.notificationType is not null then 0 else 1 end,
              case when p.hospitalId is not null then 0 when p.tenantId is not null then 1 else 2 end
            """)
    List<NotificationPreference> findEffective(@Param("userId") UUID userId,
                                                @Param("type") NotificationType type,
                                                @Param("channel") NotificationChannel channel,
                                                @Param("tenantId") UUID tenantId,
                                                @Param("hospitalId") UUID hospitalId);

    @Query("""
            select p from NotificationPreference p
            where p.userId = :userId and p.channel = :channel
              and ((:type is null and p.notificationType is null) or p.notificationType = :type)
              and ((:tenantId is null and p.tenantId is null) or p.tenantId = :tenantId)
              and ((:hospitalId is null and p.hospitalId is null) or p.hospitalId = :hospitalId)
            """)
    Optional<NotificationPreference> findExact(@Param("userId") UUID userId,
                                                @Param("type") NotificationType type,
                                                @Param("channel") NotificationChannel channel,
                                                @Param("tenantId") UUID tenantId,
                                                @Param("hospitalId") UUID hospitalId);
}
