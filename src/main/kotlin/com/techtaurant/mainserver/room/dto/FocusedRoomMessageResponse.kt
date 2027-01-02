package com.techtaurant.mainserver.room.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "aroundMessageId로 찾은 메시지나 답글")
data class FocusedRoomMessageResponse(
    @field:Schema(description = "찾은 메시지나 답글의 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "대화의 맨 위 메시지 ID. 맨 위 메시지를 찾았으면 id와 같습니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val rootMessageId: UUID,
    @field:Schema(description = "작성자 이름. 내가 차단한 사람의 답글이면 가짜 이름입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val authorName: String,
    @field:Schema(
        description = "일반 글자 본문. 링크나 이미지만 올렸거나 내가 차단한 사람의 답글이면 빈 문자열입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val content: String,
    @field:Schema(description = "내가 차단한 사람의 답글인지", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    val isBanned: Boolean,
    @field:Schema(
        description =
            "kinds에 맞지 않아 대화 목록에 없는지. true이면 대화 목록(바깥의 content)은 거른 결과의 최근 대화이고, " +
                "이 객체의 content는 그대로 찾은 메시지의 것입니다. 답글은 맨 위 메시지의 종류를 따릅니다",
        example = "false",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val isHiddenByFilter: Boolean,
)
