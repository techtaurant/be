package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class FollowNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.FOLLOW

    override val requiredTargets: List<NotificationTargetKey<*>> = emptyList()
}
