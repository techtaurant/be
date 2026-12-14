package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import java.util.UUID

// 행위자(USER)와 조직(ORGANIZATION)을 인자로 받아 행위자 이름과 조직 이름을 담은 문구 하나로 보여 주는 조직 알림들이 같은 렌더링을 쓴다.
internal abstract class ActorOrganizationNotificationListItemRenderStrategy(
    private val notificationPayloadService: NotificationPayloadService,
    private val notificationTargetLoader: NotificationTargetLoader,
    private val notificationImageUrlResolver: NotificationImageUrlResolver,
) : NotificationListItemRenderStrategy {
    protected abstract val messageKey: String

    override fun render(commands: List<NotificationListItemRenderCommand>): Map<UUID, NotificationListItemResponse> {
        if (commands.isEmpty()) {
            return emptyMap()
        }

        val actorUserIds = commands.mapNotNull { it.arguments.findTargetId(NotificationTargetType.USER) }
        val actorsById = notificationTargetLoader.findUsersById(actorUserIds)
        val actorProfileImageUrlByUserId =
            notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(actorsById)

        val organizationIds = commands.mapNotNull { it.arguments.findTargetId(NotificationTargetType.ORGANIZATION) }
        val organizationsById = notificationTargetLoader.findOrganizationsById(organizationIds)

        return commands.associate { command ->
            val recipient = command.recipient
            val notificationId = recipient.notification.id!!
            val actor = command.arguments.findTargetId(NotificationTargetType.USER)?.let(actorsById::get)
            val organization = command.arguments.findTargetId(NotificationTargetType.ORGANIZATION)?.let(organizationsById::get)
            val media =
                NotificationPayloadService.NotificationPayloadMedia(
                    url = notificationImageUrlResolver.resolveActorProfileImageUrl(actor, actorProfileImageUrlByUserId),
                )

            notificationId to
                NotificationListItemResponse.from(
                    recipient = recipient,
                    payloadHtml =
                        notificationPayloadService.buildPayload(
                            messageKey = messageKey,
                            messageArguments = listOf(actor?.name.orEmpty(), organization?.name.orEmpty()),
                        ),
                    thumbnailUrl = notificationPayloadService.resolveThumbnailUrl(media),
                    arguments = command.arguments,
                )
        }
    }
}
