package com.techtaurant.mainserver.room.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "다른 방에서 달린 답글의 알림")
data class RoomReplyNoticeResponse(
    @field:Schema(description = "알리는 답글의 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val replyMessageId: UUID,
    @field:Schema(description = "대화의 맨 위 메시지 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val rootMessageId: UUID,
    @field:Schema(description = "답글을 쓴 사람의 이름", example = "김디비", requiredMode = Schema.RequiredMode.REQUIRED)
    val replierName: String,
    @field:Schema(
        description = "맨 위 메시지 본문의 앞 40자. 더 길면 끝에 …를 붙이고, 본문이 없으면 빈 문자열입니다",
        example = "운영 DB 일지 3편 올렸어요",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val rootContentPreview: String,
)
