package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface NotificationRecipientRepositoryCustom {
    NotificationRecipient save(NotificationRecipient recipient);

    List<NotificationRecipient> saveAll(Iterable<NotificationRecipient> recipients);

    Optional<NotificationRecipient> findById(UUID id);

    List<NotificationRecipient> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    List<NotificationRecipient> findAllByRecipientUserIdOrderByCreatedAtDescIdDesc(UUID userId, Pageable pageable);

    List<NotificationRecipient> findPageByUserIdAndCursor(
            UUID userId, Instant cursorCreatedAt, UUID cursorId, Pageable pageable);

    List<NotificationRecipient> findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
            UUID userId, Collection<UUID> notificationIds);

    long countByRecipientUserIdAndReadAtIsNull(UUID userId);
}
