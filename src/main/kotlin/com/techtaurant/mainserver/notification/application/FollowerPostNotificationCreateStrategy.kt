package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class FollowerPostNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.FOLLOWER_POST

    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.POST)
}
