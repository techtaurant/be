package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface NotificationArgumentRepository
        extends Repository<NotificationArgument, UUID>, NotificationArgumentRepositoryCustom {
    @Override
    List<NotificationArgument> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    @Override
    List<NotificationArgument> findAllByNotificationIdInOrderByCreatedAtAsc(Collection<UUID> notificationIds);
}
