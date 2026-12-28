package com.techtaurant.mainserver.notification.dto

import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationCategory
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "알림 목록 아이템")
data class NotificationListItemResponse(
    @field:Schema(description = "알림 ID")
    val id: UUID,
    @field:Schema(description = "알림 타입", example = "FOLLOW")
    val type: NotificationType,
    @field:Schema(description = "알림 분류", example = "FOLLOW")
    val category: NotificationCategory,
    @field:Schema(
        description = "행동한 사람. 그 사람의 계정이 없으면 null",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val actor: UserSummaryResponse?,
    @field:Schema(
        description = "행동한 사람의 이름 뒤에 붙는 문구. HTML이 아니다",
        example = "내 글에 댓글을 남겼어요",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val actionText: String,
    @field:Schema(
        description = "본문 일부. HTML이 아니며, 100자를 넘으면 앞 100자에 ...을 붙인다. 보여 줄 내용이 없으면 null",
        example = "저희는 DTO 매핑부터 옮겼어요.",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val contentPreview: String?,
    @field:Schema(
        description = "일어난 곳의 이름. 팔로우 알림이거나 글이나 조직을 찾지 못하면 null",
        example = "하나 블로그",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val placeText: String?,
    @field:Schema(
        description = "메시지 알림을 누르면 열 방의 ID. 메시지 알림이 아니거나 그 대화가 올라간 방이 없으면 null",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val roomId: UUID?,
    @field:Schema(
        description = "줄 댓글이 달린 줄의 ID. UUID가 아닌 글자이며, 줄 댓글이 아니거나 그 줄이 없어졌으면 null",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val lineId: String?,
    @field:Schema(description = "알림 HTML payload")
    val payloadHtml: String,
    @field:Schema(description = "알림 썸네일 URL")
    val thumbnailUrl: String,
    @field:Schema(description = "읽음 여부")
    val isRead: Boolean,
    @field:Schema(description = "읽음 시각", nullable = true)
    val readAt: Instant?,
    @field:Schema(description = "알림 생성 시각")
    val createdAt: Instant,
    @field:Schema(description = "알림 메시지 인자 목록")
    val arguments: List<NotificationArgumentResponse>,
) {
    companion object {
        fun from(
            recipient: NotificationRecipient,
            actor: UserSummaryResponse?,
            actionText: String,
            contentPreview: String?,
            placeText: String?,
            payloadHtml: String,
            thumbnailUrl: String,
            arguments: List<NotificationArgument>,
        ): NotificationListItemResponse {
            val notification = recipient.notification

            return NotificationListItemResponse(
                id = notification.id!!,
                type = notification.type,
                category = notification.type.category,
                actor = actor,
                actionText = actionText,
                contentPreview = contentPreview,
                placeText = placeText,
                roomId = null,
                lineId = null,
                payloadHtml = payloadHtml,
                thumbnailUrl = thumbnailUrl,
                isRead = recipient.readAt != null,
                readAt = recipient.readAt,
                createdAt = recipient.createdAt,
                arguments =
                    arguments
                        .sortedWith(
                            compareBy<NotificationArgument>(
                                { if (it.targetType == NotificationTargetType.USER) 0 else 1 },
                                { it.createdAt },
                                { it.id },
                            ),
                        ).map(NotificationArgumentResponse::from),
            )
        }
    }
}
