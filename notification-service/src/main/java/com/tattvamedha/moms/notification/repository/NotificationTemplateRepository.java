package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.NotificationTemplate;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplate, UUID> {
    @Query("""
            select t from NotificationTemplate t
            where t.code = :code
              and t.channel = :channel
              and t.locale = :locale
              and t.active = true
              and (t.tenantId = :tenantId or t.tenantId is null)
              and (t.hospitalId = :hospitalId or t.hospitalId is null)
            order by
              case when t.hospitalId is not null then 0 when t.tenantId is not null then 1 else 2 end,
              t.versionNumber desc
            """)
    List<NotificationTemplate> findCandidates(@Param("code") String code,
                                               @Param("channel") NotificationChannel channel,
                                               @Param("locale") String locale,
                                               @Param("tenantId") UUID tenantId,
                                               @Param("hospitalId") UUID hospitalId,
                                               Pageable pageable);

    List<NotificationTemplate> findByCodeAndChannelOrderByVersionNumberDesc(String code, NotificationChannel channel);
    List<NotificationTemplate> findByNotificationTypeAndChannelOrderByCodeAscVersionNumberDesc(NotificationType type, NotificationChannel channel);

    @Query("""
            select coalesce(max(t.versionNumber), 0) from NotificationTemplate t
            where t.code = :code and t.channel = :channel and t.locale = :locale
              and ((:tenantId is null and t.tenantId is null) or t.tenantId = :tenantId)
              and ((:hospitalId is null and t.hospitalId is null) or t.hospitalId = :hospitalId)
            """)
    int findMaxVersion(@Param("code") String code,
                       @Param("channel") NotificationChannel channel,
                       @Param("locale") String locale,
                       @Param("tenantId") UUID tenantId,
                       @Param("hospitalId") UUID hospitalId);

    /**
     * Template list, scoped and filtered in PostgreSQL. A null tenant/hospital means "not restricted"
     * (platform administrators); otherwise global templates (null scope) are visible to everyone.
     */
    @org.springframework.data.jpa.repository.Query("""
            select t from NotificationTemplate t
            where (:tenantId is null or t.tenantId is null or t.tenantId = :tenantId)
              and (:hospitalId is null or t.hospitalId is null or t.hospitalId = :hospitalId)
              and (:type is null or t.notificationType = :type)
              and (:channel is null or t.channel = :channel)
              and (:q = '' or lower(t.code) like :q)
            """)
    org.springframework.data.domain.Page<NotificationTemplate> search(
            @org.springframework.data.repository.query.Param("tenantId") java.util.UUID tenantId,
            @org.springframework.data.repository.query.Param("hospitalId") java.util.UUID hospitalId,
            @org.springframework.data.repository.query.Param("type") com.tattvamedha.moms.notification.entity.enums.NotificationType type,
            @org.springframework.data.repository.query.Param("channel") com.tattvamedha.moms.notification.entity.enums.NotificationChannel channel,
            @org.springframework.data.repository.query.Param("q") String q,
            org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from NotificationTemplate t where t.id = :id")
    java.util.Optional<NotificationTemplate> lockForDelete(@org.springframework.data.repository.query.Param("id") java.util.UUID id);
}
