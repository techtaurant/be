package com.techtaurant.mainserver.room.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "앞뒤로 이어 읽는 방 대화 응답")
data class RoomTimelineResponse(
    @field:Schema(description = "방에 올라온 순서의 대화. 어느 쪽으로 읽어도 오래된 것이 앞입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val content: List<RoomTimelineEntryResponse>,
    @field:Schema(
        description = "이전 대화를 읽는 커서. 더 오래된 대화가 없으면 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val previousCursor: String?,
    @field:Schema(description = "더 오래된 대화가 있는지", requiredMode = Schema.RequiredMode.REQUIRED)
    val hasPrevious: Boolean,
    @field:Schema(
        description =
            "다음 대화를 읽는 커서. hasNext가 false여도 주며, 나중에 그대로 보내면 그 뒤에 올라온 대화만 옵니다. " +
                "보이는 대화가 없는 방이거나 읽을 수 없는 커서를 보냈으면 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val nextCursor: String?,
    @field:Schema(description = "더 새로운 대화가 있는지", requiredMode = Schema.RequiredMode.REQUIRED)
    val hasNext: Boolean,
    @field:Schema(description = "이번에 읽은 대화의 수", example = "20", requiredMode = Schema.RequiredMode.REQUIRED)
    val size: Int,
    @field:Schema(
        description = "aroundMessageId로 찾은 메시지나 답글. 이 방에서 볼 수 없거나, aroundMessageId를 보내지 않았거나, cursor와 함께 보냈으면 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val focusedMessage: FocusedRoomMessageResponse?,
)
