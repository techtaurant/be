package com.techtaurant.mainserver.notification.infrastructure.out

import com.techtaurant.mainserver.notification.dto.NotificationCursor
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.data.domain.Pageable
import java.time.Instant
import java.util.UUID

interface NotificationRecipientRepository {
    fun save(recipient: NotificationRecipient): NotificationRecipient

    fun saveAll(recipients: Iterable<NotificationRecipient>): List<NotificationRecipient>

    fun findById(id: UUID): java.util.Optional<NotificationRecipient>

    fun findAllByNotificationIdOrderByCreatedAtAsc(notificationId: UUID): List<NotificationRecipient>

    fun findPageByUserIdAndTypesAndCursor(
        userId: UUID,
        types: Collection<NotificationType>,
        cursor: NotificationCursor?,
        pageable: Pageable,
    ): List<NotificationRecipient>

    fun findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
        userId: UUID,
        notificationIds: Collection<UUID>,
    ): List<NotificationRecipient>

    fun findUnreadRecipientUserIdsByTargetsForUpdate(
        targetType: NotificationTargetType,
        targetIds: Collection<UUID>,
    ): Set<UUID>

    fun countByRecipientUserIdAndReadAtIsNull(userId: UUID): Long

    fun markAllAsReadByUserId(
        userId: UUID,
        readAt: Instant,
    ): Int

    fun countUnreadByUserIds(userIds: Collection<UUID>): Map<UUID, Long>
}
