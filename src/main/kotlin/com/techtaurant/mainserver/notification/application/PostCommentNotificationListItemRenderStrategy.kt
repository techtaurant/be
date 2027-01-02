package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class PostCommentNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.POST_COMMENT

    override val requiredTargets: Set<NotificationTargetKey<*>> =
        setOf(NotificationTargetKeys.USER, NotificationTargetKeys.POST, NotificationTargetKeys.COMMENT)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)
        val post = command.target(NotificationTargetKeys.POST)

        return NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(actor?.name.orEmpty(), post?.title.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
            actionMessageKey = ACTION_MESSAGE_KEY,
            contentPreview = command.commentPreview(),
        )
    }

    private companion object {
        const val MESSAGE_KEY = "notification.payload.post-comment"
        const val ACTION_MESSAGE_KEY = "notification.action.post-comment"
    }
}
