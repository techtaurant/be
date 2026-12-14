package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class CommentLikeNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.COMMENT_LIKE

    override val requiredTargets: Set<NotificationTargetType> = setOf(NotificationTargetType.USER)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage =
        NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(command.actor?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(command.actor),
        )

    private companion object {
        const val MESSAGE_KEY = "notification.payload.comment-like"
    }
}
