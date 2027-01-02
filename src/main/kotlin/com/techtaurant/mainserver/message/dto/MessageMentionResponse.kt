package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "메시지에서 언급된 사용자")
data class MessageMentionResponse(
    @field:Schema(description = "언급된 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val userId: UUID,
    @field:Schema(
        description = "메시지를 쓸 때의 아이디. 소문자이며, 나중에 아이디를 바꿔도 그대로입니다",
        example = "minjun",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val handle: String,
)
