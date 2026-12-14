package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationJoinApprovedNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.ORGANIZATION_JOIN_APPROVED

    override val requiredTargets: Set<NotificationTargetType> = setOf(NotificationTargetType.USER, NotificationTargetType.ORGANIZATION)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage =
        NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(command.actor?.name.orEmpty(), command.organization?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(command.actor),
        )

    private companion object {
        const val MESSAGE_KEY = "notification.payload.organization-join-approved"
    }
}
