package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class CommentReplyNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.COMMENT_REPLY

    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.POST, NotificationTargetKeys.COMMENT)
}
