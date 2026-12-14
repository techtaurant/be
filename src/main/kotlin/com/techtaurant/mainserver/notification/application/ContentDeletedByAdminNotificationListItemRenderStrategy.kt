package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class ContentDeletedByAdminNotificationListItemRenderStrategy(
    private val notificationPayloadService: NotificationPayloadService,
    private val notificationTargetLoader: NotificationTargetLoader,
    private val notificationImageUrlResolver: NotificationImageUrlResolver,
) : NotificationListItemRenderStrategy {
    override val type: NotificationType = NotificationType.CONTENT_DELETED_BY_ADMIN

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
                            messageKey = selectMessageKey(command.arguments),
                            messageArguments = listOf(actor?.name.orEmpty(), organization?.name.orEmpty()),
                        ),
                    thumbnailUrl = notificationPayloadService.resolveThumbnailUrl(media),
                    arguments = command.arguments,
                )
        }
    }

    // 삭제된 글·시리즈는 행이 없어 제목을 읽을 수 없으므로, 문구는 삭제된 콘텐츠의 종류만 알려 준다.
    private fun selectMessageKey(arguments: List<NotificationArgument>): String =
        if (arguments.findTargetId(NotificationTargetType.SERIES) != null) {
            SERIES_MESSAGE_KEY
        } else {
            POST_MESSAGE_KEY
        }

    private companion object {
        const val POST_MESSAGE_KEY = "notification.payload.content-deleted-by-admin.post"
        const val SERIES_MESSAGE_KEY = "notification.payload.content-deleted-by-admin.series"
    }
}
