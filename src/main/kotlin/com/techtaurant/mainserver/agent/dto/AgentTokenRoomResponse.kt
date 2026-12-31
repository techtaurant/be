package com.techtaurant.mainserver.agent.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "토큰으로 글과 메시지를 쓸 수 있는 방")
data class AgentTokenRoomResponse(
    @field:Schema(description = "방 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
)
