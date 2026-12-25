package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationInviteNotificationListItemRenderStrategy(
    notificationPayloadService: NotificationPayloadService,
    notificationPayloadResourceResolver: NotificationPayloadResourceResolver,
) : ActorOrganizationNotificationListItemRenderStrategy(notificationPayloadService, notificationPayloadResourceResolver) {
    override val type: NotificationType = NotificationType.ORGANIZATION_INVITE

    override val messageKey: String = "notification.payload.organization-invite"
}
