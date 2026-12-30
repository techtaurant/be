package com.techtaurant.mainserver.realtime.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "참여한 방의 안 읽은 수가 바뀐 이벤트의 데이터")
data class RoomUnreadCountPayload(
    @field:Schema(description = "안 읽은 수가 바뀐 방의 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val roomId: UUID,
    @field:Schema(
        description = "지금 안 읽은 맨 위 메시지 수. 참여한 방 목록의 unreadCount와 같은 규칙으로 100까지만 셉니다",
        example = "5",
        minimum = "0",
        maximum = "100",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val unreadCount: Int,
)
