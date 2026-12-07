package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, UUID> {
    List<NotificationDelivery> findByNotificationIdOrderByCreatedAtAsc(UUID notificationId);
    long countByNotificationIdAndStatusIn(UUID notificationId, Collection<DeliveryStatus> statuses);
    Optional<NotificationDelivery> findFirstByProviderMessageId(String providerMessageId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from NotificationDelivery d join fetch d.notification where d.id = :id")
    Optional<NotificationDelivery> findByIdForUpdate(@Param("id") UUID id);

    @Query("select d.id from NotificationDelivery d where d.status in :statuses and d.nextAttemptAt <= :now order by d.nextAttemptAt asc")
    List<UUID> findDueIds(@Param("statuses") Collection<DeliveryStatus> statuses,
                          @Param("now") Instant now,
                          Pageable pageable);

    List<NotificationDelivery> findAllByRecipientUserIdAndChannelOrderByCreatedAtDesc(
            UUID recipientUserId, NotificationChannel channel);
    Optional<NotificationDelivery> findByIdAndRecipientUserIdAndChannel(
            UUID id, UUID recipientUserId, NotificationChannel channel);
    long countByRecipientUserIdAndChannelAndReadAtIsNullAndArchivedAtIsNull(
            UUID recipientUserId, NotificationChannel channel);

    /** Unread messages in the inbox: delivered ones only (see {@link #inbox}). */
    @Query("select count(d) from NotificationDelivery d where d.recipientUserId = :userId and d.channel = :channel "
            + "and d.readAt is null and d.archivedAt is null and d.status in (com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.SENT, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.DELIVERED, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.READ)")
    long countUnreadDelivered(@Param("userId") UUID userId, @Param("channel") NotificationChannel channel);
    List<NotificationDelivery> findAllByRecipientUserIdAndChannelAndReadAtIsNullAndArchivedAtIsNull(
            UUID recipientUserId, NotificationChannel channel);
    List<NotificationDelivery> findAllByRecipientUserIdAndChannelAndReadAtIsNotNullAndArchivedAtIsNull(
            UUID recipientUserId, NotificationChannel channel);

    // ---- In-app inbox: filtered and paged in PostgreSQL; the notification row is fetched in the same query (no N+1).
    // Only messages that have actually been delivered: a reminder scheduled for next week, or one cancelled with its
    // appointment, is not in the inbox (local QA 5 Dec 2026: both were shown at once).
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "notification")
    @Query(value = """
            select d from NotificationDelivery d
            where d.recipientUserId = :userId and d.channel = :channel
              and d.status in (com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.SENT, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.DELIVERED, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.READ)
              and (:view <> 'UNREAD' or (d.readAt is null and d.archivedAt is null))
              and (:view <> 'READ' or (d.readAt is not null and d.archivedAt is null))
              and (:view <> 'ARCHIVED' or d.archivedAt is not null)
              and (:view <> 'ALL' or d.archivedAt is null)
            """,
            countQuery = """
            select count(d) from NotificationDelivery d
            where d.recipientUserId = :userId and d.channel = :channel
              and d.status in (com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.SENT, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.DELIVERED, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.READ)
              and (:view <> 'UNREAD' or (d.readAt is null and d.archivedAt is null))
              and (:view <> 'READ' or (d.readAt is not null and d.archivedAt is null))
              and (:view <> 'ARCHIVED' or d.archivedAt is not null)
              and (:view <> 'ALL' or d.archivedAt is null)
            """)
    org.springframework.data.domain.Page<NotificationDelivery> inbox(@Param("userId") UUID userId,
            @Param("channel") NotificationChannel channel, @Param("view") String view, Pageable pageable);

    /** Bulk update: no rows are loaded into memory. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("update NotificationDelivery d set d.readAt = :now where d.recipientUserId = :userId and d.channel = :channel and d.readAt is null and d.archivedAt is null "
            + "and d.status in (com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.SENT, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.DELIVERED, com.tattvamedha.moms.notification.entity.enums.DeliveryStatus.READ)")
    int markAllRead(@Param("userId") UUID userId, @Param("channel") NotificationChannel channel, @Param("now") Instant now);

    @org.springframework.data.jpa.repository.Modifying
    @Query("update NotificationDelivery d set d.archivedAt = :now where d.recipientUserId = :userId and d.channel = :channel and d.readAt is not null and d.archivedAt is null")
    int archiveRead(@Param("userId") UUID userId, @Param("channel") NotificationChannel channel, @Param("now") Instant now);
}
