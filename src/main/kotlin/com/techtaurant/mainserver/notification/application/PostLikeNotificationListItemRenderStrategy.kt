package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class PostLikeNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.POST_LIKE

    override val requiredTargets: Set<NotificationTargetKey<*>> = setOf(NotificationTargetKeys.USER, NotificationTargetKeys.POST)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)
        val post = command.target(NotificationTargetKeys.POST)

        return NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(actor?.name.orEmpty(), post?.title.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
            actionMessageKey = ACTION_MESSAGE_KEY,
            contentPreview = command.postTitlePreview(),
        )
    }

    private companion object {
        const val MESSAGE_KEY = "notification.payload.post-like"
        const val ACTION_MESSAGE_KEY = "notification.action.post-like"
    }
}
