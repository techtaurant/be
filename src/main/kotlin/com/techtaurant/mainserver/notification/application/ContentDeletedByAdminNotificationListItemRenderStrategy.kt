package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class ContentDeletedByAdminNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.CONTENT_DELETED_BY_ADMIN

    override val requiredTargets: Set<NotificationTargetKey<*>> =
        setOf(NotificationTargetKeys.USER, NotificationTargetKeys.ORGANIZATION)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)
        val organization = command.target(NotificationTargetKeys.ORGANIZATION)

        return NotificationListItemMessage(
            messageKey = selectMessageKey(command.arguments),
            messageArguments = listOf(actor?.name.orEmpty(), organization?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
        )
    }

    // 삭제된 글·시리즈는 행이 없어 제목을 읽을 수 없으므로, 문구는 삭제된 콘텐츠의 종류만 알려 준다.
    private fun selectMessageKey(arguments: List<NotificationArgument>): String =
        if (arguments.findTargetId(NotificationTargetType.SERIES) != null) {
            SERIES_MESSAGE_KEY
        } else {
            POST_MESSAGE_KEY
        }

    private companion object {
        const val POST_MESSAGE_KEY = "notification.payload.content-deleted-by-admin.post"
        const val SERIES_MESSAGE_KEY = "notification.payload.content-deleted-by-admin.series"
    }
}
