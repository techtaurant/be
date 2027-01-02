package com.techtaurant.mainserver.realtime.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "방의 지금 대화 중인 사람 수 이벤트의 데이터")
data class RoomOnlineCountPayload(
    @field:Schema(description = "방 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val roomId: UUID,
    @field:Schema(
        description = "지금 그 방 화면을 연 로그인 사용자 수",
        example = "12",
        minimum = "0",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val onlineCount: Int,
)
