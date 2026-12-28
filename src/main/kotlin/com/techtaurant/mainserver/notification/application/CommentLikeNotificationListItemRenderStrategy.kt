package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class CommentLikeNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.COMMENT_LIKE

    override val requiredTargets: Set<NotificationTargetKey<*>> = setOf(NotificationTargetKeys.USER)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)

        return NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(actor?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
        )
    }

    private companion object {
        const val MESSAGE_KEY = "notification.payload.comment-like"
    }
}
