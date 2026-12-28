package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "메시지가 올라간 방 정보")
data class MessageRoomResponse(
    @field:Schema(description = "방(태그) ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
)
