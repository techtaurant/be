package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "맨 위 메시지와 답글 미리보기")
data class MessageThreadResponse(
    @field:Schema(description = "맨 위 메시지", requiredMode = Schema.RequiredMode.REQUIRED)
    val message: MessageResponse,
    @field:Schema(
        description =
            "대화 순서로 편 답글. 맨 위 메시지에 바로 단 답글 앞 2개와 그 답글마다 아래 답글 앞 2개입니다. " +
                "펼칠 답글을 정하면 그 답글까지 모두 담고, 합쳐서 100개를 넘으면 앞 100개만 담습니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val replies: List<MessageResponse>,
    @field:Schema(
        description = "맨 위 메시지에 바로 단 답글의 수. 지운 답글은 세지 않습니다",
        example = "5",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val directReplyCount: Int,
)
