package com.techtaurant.mainserver.notification.infrastructure.out

import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import java.util.UUID

interface NotificationRepository {
    fun save(notification: Notification): Notification

    fun deleteAll(notifications: Iterable<Notification>)

    fun deleteByTargets(
        targetType: NotificationTargetType,
        targetIds: Collection<UUID>,
    )

    fun findAll(): List<Notification>

    fun findById(id: UUID): java.util.Optional<Notification>

    fun findAllByTypeAndActorAndTarget(
        type: NotificationType,
        actorUserId: UUID,
        targetType: NotificationTargetType,
        targetId: UUID,
        actorTargetType: NotificationTargetType = NotificationTargetType.USER,
    ): List<Notification>
}
