package com.techtaurant.mainserver.room.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "방 읽음 처리 요청")
data class MarkRoomReadRequest(
    @field:Schema(
        description = "화면에서 읽은 마지막 맨 위 메시지의 ID. 그 메시지가 이 방에 올라온 시각까지 읽은 것으로 봅니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val lastReadMessageId: UUID,
)
