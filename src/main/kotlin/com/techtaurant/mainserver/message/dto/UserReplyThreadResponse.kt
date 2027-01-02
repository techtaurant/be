package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "사용자가 단 답글과 그 답글까지 이어지는 대화")
data class UserReplyThreadResponse(
    @field:Schema(description = "대화의 맨 위 메시지", requiredMode = Schema.RequiredMode.REQUIRED)
    val message: MessageResponse,
    @field:Schema(
        description =
            "앞의 것이 뒤의 것의 부모인 한 줄의 답글. 마지막이 이 사용자의 답글이고, " +
                "그 앞의 답글은 가까운 것부터 20개까지만 담습니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val replies: List<MessageResponse>,
)
