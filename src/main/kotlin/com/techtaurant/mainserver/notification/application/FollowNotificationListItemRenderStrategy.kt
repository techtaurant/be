package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class FollowNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.FOLLOW

    override val requiredTargets: Set<NotificationTargetKey<*>> = setOf(NotificationTargetKeys.USER)

    // 팔로우 알림 인자에는 수신자 자신도 USER로 들어 있으므로, 이를 걸러 내야 행위자를 찾을 수 있다.
    override fun normalizeArguments(
        arguments: List<NotificationArgument>,
        recipientUserId: UUID,
    ): List<NotificationArgument> = arguments.filterNot { it.targetType == NotificationTargetType.USER && it.targetId == recipientUserId }

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)

        return NotificationListItemMessage(
            messageKey = "notification.payload.follow",
            messageArguments = listOf(actor?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
            actionMessageKey = "notification.action.follow",
        )
    }
}
