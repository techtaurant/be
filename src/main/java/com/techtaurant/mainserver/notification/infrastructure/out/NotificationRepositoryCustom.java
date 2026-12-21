package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepositoryCustom {
    Notification save(Notification notification);

    void deleteAll(Iterable<Notification> notifications);

    List<Notification> findAll();

    Optional<Notification> findById(UUID id);

    List<Notification> findAllByTypeAndActorAndTarget(
            NotificationType type,
            UUID actorUserId,
            NotificationTargetType targetType,
            UUID targetId,
            NotificationTargetType actorTargetType);

    /**
     * actorTargetType을 기본값(USER)으로 두고
     * {@link #findAllByTypeAndActorAndTarget(NotificationType, UUID, NotificationTargetType, UUID, NotificationTargetType)}를 수행합니다.
     */
    default List<Notification> findAllByTypeAndActorAndTarget(
            NotificationType type, UUID actorUserId, NotificationTargetType targetType, UUID targetId) {
        return findAllByTypeAndActorAndTarget(type, actorUserId, targetType, targetId, NotificationTargetType.USER);
    }
}
