package com.techtaurant.mainserver.realtime.dto

import com.techtaurant.mainserver.message.enums.MessageKind
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "새 메시지 이벤트의 데이터. 내용은 답글 묶음 조회 API로 읽는다")
data class MessageCreatedPayload(
    @field:Schema(description = "새로 생긴 메시지나 답글의 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val messageId: UUID,
    @field:Schema(
        description = "그 대화의 맨 위 메시지 ID. 맨 위 메시지가 생겼으면 messageId와 같습니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val rootMessageId: UUID,
    @field:Schema(
        description = "새로 생긴 메시지의 종류. MESSAGE 보통 메시지, POST 글의 대표 메시지, LINE 줄 댓글, LINK 링크 공유, REPLY 답글",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val kind: MessageKind,
    @field:Schema(
        description = "맨 위 메시지가 올라간 방의 ID 모두. 답글이어도 맨 위 메시지의 방이고, 태그 없이 발행한 글의 대화면 빈 배열입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val roomIds: List<UUID>,
)
