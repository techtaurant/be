package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.organization.entity.Organization
import org.springframework.stereotype.Component

@Component
internal class OrganizationInviteNotificationListItemRenderStrategy : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.ORGANIZATION_INVITE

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
            contentPreview = organization?.let(::selectInviteGuide),
        )
    }

    private fun selectInviteGuide(organization: Organization): NotificationContentPreview =
        NotificationContentPreview.LocalizedMessage(
            if (organization.isAcceptingJoinRequests) GUIDE_MESSAGE_KEY else INVITE_ONLY_GUIDE_MESSAGE_KEY,
        )

    private companion object {
        const val MESSAGE_KEY = "notification.payload.organization-invite"
        const val ACTION_MESSAGE_KEY = "notification.action.organization-invite"
        const val GUIDE_MESSAGE_KEY = "notification.preview.organization-invite"
        const val INVITE_ONLY_GUIDE_MESSAGE_KEY = "notification.preview.organization-invite.invite-only"
    }
}
