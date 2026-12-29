package com.techtaurant.mainserver.room.dto

import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.room.enums.RoomTimelineEntryType
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "방 대화의 한 칸")
data class RoomTimelineEntryResponse(
    @field:Schema(description = "칸의 종류. MESSAGE 맨 위 메시지와 답글 묶음", requiredMode = Schema.RequiredMode.REQUIRED)
    val type: RoomTimelineEntryType,
    @field:Schema(description = "방에 올라온 시각", example = "2026-12-25T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val createdAt: Instant,
    @field:Schema(
        description = "맨 위 메시지와 답글 미리보기. 묶음이 없는 종류의 칸은 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val thread: MessageThreadResponse?,
)
