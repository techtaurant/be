package com.techtaurant.mainserver.message.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.util.UUID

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
    @field:Schema(
        description = "답글을 단 방의 ID. 방 화면에서만 보냅니다. 없거나 그 메시지가 올라간 방이 아니면 다른 방에 알리지 않고 답글만 저장합니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val roomId: UUID? = null,
    @field:Schema(description = "등록된 링크 ID. 링크를 붙이면 본문은 비워도 됩니다", nullable = true)
    val linkId: UUID? = null,
)
