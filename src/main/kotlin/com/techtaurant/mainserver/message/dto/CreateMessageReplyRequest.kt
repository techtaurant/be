package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

private const val MAX_REPLY_CONTENT_LENGTH = 2_000

@Schema(description = "답글 작성 요청")
data class CreateMessageReplyRequest(
    @field:Size(max = MAX_REPLY_CONTENT_LENGTH, message = "본문은 최대 2,000자까지 가능합니다")
    @field:Schema(
        description = "일반 글자 본문. 앞뒤 공백은 제거합니다",
        example = "저도 같은 증상이었어요",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val content: String,
)
