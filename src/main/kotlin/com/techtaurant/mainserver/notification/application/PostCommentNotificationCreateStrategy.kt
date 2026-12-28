package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class PostCommentNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.POST_COMMENT

    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.POST, NotificationTargetKeys.COMMENT)
}
