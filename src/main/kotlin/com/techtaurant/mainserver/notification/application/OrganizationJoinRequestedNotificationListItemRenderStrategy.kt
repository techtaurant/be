package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class OrganizationJoinRequestedNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.ORGANIZATION_JOIN_REQUESTED

    override val requiredTargets: Set<NotificationTargetKey<*>> = setOf(NotificationTargetKeys.USER, NotificationTargetKeys.ORGANIZATION)

    override fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage {
        val actor = command.target(NotificationTargetKeys.USER)
        val organization = command.target(NotificationTargetKeys.ORGANIZATION)

        return NotificationListItemMessage(
            messageKey = MESSAGE_KEY,
            messageArguments = listOf(actor?.name.orEmpty(), organization?.name.orEmpty()),
            thumbnailSource = NotificationThumbnailSource.ActorProfileImage(actor),
            actionMessageKey = ACTION_MESSAGE_KEY,
            actionMessageArguments = listOf(organization?.name.orEmpty()),
        )
    }

    private companion object {
        const val MESSAGE_KEY = "notification.payload.organization-join-requested"
        const val ACTION_MESSAGE_KEY = "notification.action.organization-join-requested"
    }
}
