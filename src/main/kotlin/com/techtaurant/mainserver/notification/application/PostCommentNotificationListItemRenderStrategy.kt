package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class PostCommentNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.POST_COMMENT

    override val requiredTargets: Set<NotificationTargetType> = setOf(NotificationTargetType.USER, NotificationTargetType.POST)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage =
        NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(command.actor?.name.orEmpty(), command.post?.title.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(command.actor),
        )

    private companion object {
        const val MESSAGE_KEY = "notification.payload.post-comment"
    }
}
