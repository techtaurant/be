package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.notification.dto.MarkAllNotificationsReadResponse
import com.techtaurant.mainserver.notification.dto.NotificationCursor
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse
import com.techtaurant.mainserver.notification.enums.NotificationCategory
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class NotificationReadService(
    private val notificationRecipientRepository: NotificationRecipientRepository,
    private val notificationListItemRenderer: NotificationListItemRenderer,
    private val eventPublisher: ApplicationEventPublisher,
) {
    @Transactional(readOnly = true)
    fun getMyNotifications(
        userId: UUID,
        category: NotificationCategory?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<NotificationListItemResponse> {
        val notificationCursor = cursor?.let { NotificationCursor.decode(it) }

        if (cursor != null && notificationCursor == null) {
            return CursorPageResponse(
                content = emptyList(),
                nextCursor = null,
                hasNext = false,
                size = 0,
            )
        }

        // 배포 중이나 롤백 뒤에는 이 버전이 모르는 종류의 알림이 DB에 있을 수 있어, 전체 조회에도 아는 종류만 조건에 넣는다.
        val types = NotificationType.entries.filter { category == null || it.category == category }
        val recipients =
            notificationRecipientRepository.findPageByUserIdAndTypesAndCursor(
                userId = userId,
                types = types,
                cursor = notificationCursor,
                pageable = PageRequest.of(0, size + 1),
            )

        val hasNext = recipients.size > size
        val content = recipients.take(size)
        val nextCursor =
            if (hasNext && content.isNotEmpty()) {
                NotificationCursor.from(content.last()).encode()
            } else {
                null
            }

        return CursorPageResponse(
            content = notificationListItemRenderer.render(content),
            nextCursor = nextCursor,
            hasNext = hasNext,
            size = content.size,
        )
    }

    @Transactional(readOnly = true)
    fun getMyUnreadNotificationCount(userId: UUID): NotificationUnreadCountResponse {
        return NotificationUnreadCountResponse(
            unreadCount = notificationRecipientRepository.countByRecipientUserIdAndReadAtIsNull(userId),
        )
    }

    @Transactional
    fun markNotificationsRead(
        userId: UUID,
        notificationIds: List<UUID>,
    ): List<NotificationListItemResponse> {
        val distinctNotificationIds = notificationIds.distinct()
        if (distinctNotificationIds.isEmpty()) {
            return emptyList()
        }

        val unreadRecipients =
            notificationRecipientRepository.findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
                userId = userId,
                notificationIds = distinctNotificationIds,
            )

        if (unreadRecipients.isEmpty()) {
            return emptyList()
        }

        val unreadRecipientsByNotificationId = unreadRecipients.associateBy { it.notification.id!! }
        val updatedRecipients = distinctNotificationIds.mapNotNull(unreadRecipientsByNotificationId::get)
        val readAt = Instant.now()
        updatedRecipients.forEach { recipient ->
            recipient.markAsRead(readAt)
        }
        notificationRecipientRepository.saveAll(updatedRecipients)
        eventPublisher.publishEvent(NotificationUnreadCountChangedEvent(setOf(userId)))

        return notificationListItemRenderer.render(updatedRecipients)
    }

    @Transactional
    fun markAllNotificationsRead(userId: UUID): MarkAllNotificationsReadResponse {
        // PostgreSQL은 마이크로초까지만 저장하므로, 응답의 시각이 저장한 값과 같도록 미리 자른다.
        val readAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val updatedCount = notificationRecipientRepository.markAllAsReadByUserId(userId, readAt)
        if (updatedCount > 0) {
            eventPublisher.publishEvent(NotificationUnreadCountChangedEvent(setOf(userId)))
        }

        return MarkAllNotificationsReadResponse(readAt = readAt)
    }
}
