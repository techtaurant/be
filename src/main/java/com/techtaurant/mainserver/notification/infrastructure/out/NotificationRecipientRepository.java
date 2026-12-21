package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface NotificationRecipientRepository
        extends Repository<NotificationRecipient, UUID>, NotificationRecipientRepositoryCustom {
    @Override
    NotificationRecipient save(NotificationRecipient recipient);

    @Override
    List<NotificationRecipient> saveAll(Iterable<NotificationRecipient> recipients);

    @Override
    Optional<NotificationRecipient> findById(UUID id);

    @Override
    List<NotificationRecipient> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    @Override
    List<NotificationRecipient> findAllByRecipientUserIdOrderByCreatedAtDescIdDesc(UUID userId, Pageable pageable);

    @Override
    List<NotificationRecipient> findPageByUserIdAndCursor(
            UUID userId, Instant cursorCreatedAt, UUID cursorId, Pageable pageable);

    @Override
    List<NotificationRecipient> findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
            UUID userId, Collection<UUID> notificationIds);

    @Override
    long countByRecipientUserIdAndReadAtIsNull(UUID userId);
}
