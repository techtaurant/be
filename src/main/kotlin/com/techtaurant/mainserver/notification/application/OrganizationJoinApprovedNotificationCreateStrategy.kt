package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationJoinApprovedNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.ORGANIZATION_JOIN_APPROVED

    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.ORGANIZATION)
}
