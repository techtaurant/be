package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationJoinRequestedNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.ORGANIZATION_JOIN_REQUESTED

    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.ORGANIZATION)
}
