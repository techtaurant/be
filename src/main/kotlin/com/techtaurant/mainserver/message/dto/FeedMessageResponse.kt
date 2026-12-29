package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "홈 피드의 메시지와 답글 단 사람")
data class FeedMessageResponse(
    @field:Schema(description = "맨 위 메시지", requiredMode = Schema.RequiredMode.REQUIRED)
    val message: MessageResponse,
    @field:Schema(
        description = "처음 답글을 단 순서로 최대 3명. 내가 차단한 사람은 빠지고, 답글이 없으면 빈 배열입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val replyAuthors: List<UserSummaryResponse>,
)
