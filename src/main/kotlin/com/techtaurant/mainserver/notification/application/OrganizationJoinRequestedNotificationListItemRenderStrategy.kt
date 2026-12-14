package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationJoinRequestedNotificationListItemRenderStrategy(
    notificationPayloadService: NotificationPayloadService,
    notificationTargetLoader: NotificationTargetLoader,
    notificationImageUrlResolver: NotificationImageUrlResolver,
) : ActorOrganizationNotificationListItemRenderStrategy(
        notificationPayloadService,
        notificationTargetLoader,
        notificationImageUrlResolver,
    ) {
    override val type: NotificationType = NotificationType.ORGANIZATION_JOIN_REQUESTED

    override val messageKey: String = "notification.payload.organization-join-requested"
}
