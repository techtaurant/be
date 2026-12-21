package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface NotificationArgumentRepositoryCustom {
    List<NotificationArgument> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    List<NotificationArgument> findAllByNotificationIdInOrderByCreatedAtAsc(Collection<UUID> notificationIds);
}
