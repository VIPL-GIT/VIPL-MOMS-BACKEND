package com.tattvamedha.moms.notification.specification;

import com.tattvamedha.moms.notification.entity.Notification;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

public final class NotificationSpecifications {
    private NotificationSpecifications() { }

    public static Specification<Notification> filtered(UUID tenantId, UUID hospitalId,
                                                        NotificationType type, NotificationStatus status,
                                                        Instant createdFrom, Instant createdTo,
                                                        String externalReference) {
        // Spring Data JPA 4 rejects null in where()/and(); an absent filter is Specification.unrestricted().
        return Specification.<Notification>unrestricted()
                .and(equal("tenantId", tenantId))
                .and(equal("hospitalId", hospitalId))
                .and(equal("notificationType", type))
                .and(equal("status", status))
                .and(createdAfter(createdFrom))
                .and(createdBefore(createdTo))
                .and(like("externalReference", externalReference));
    }

    private static <T> Specification<Notification> equal(String field, T value) {
        return value == null ? Specification.unrestricted() : (root, query, builder) -> builder.equal(root.get(field), value);
    }

    private static Specification<Notification> createdAfter(Instant value) {
        return value == null ? Specification.unrestricted() : (root, query, builder) -> builder.greaterThanOrEqualTo(root.get("createdAt"), value);
    }

    private static Specification<Notification> createdBefore(Instant value) {
        return value == null ? Specification.unrestricted() : (root, query, builder) -> builder.lessThanOrEqualTo(root.get("createdAt"), value);
    }

    private static Specification<Notification> like(String field, String value) {
        return value == null || value.isBlank() ? Specification.unrestricted() :
                (root, query, builder) -> builder.like(builder.lower(root.get(field)), "%" + value.toLowerCase() + "%");
    }
}
