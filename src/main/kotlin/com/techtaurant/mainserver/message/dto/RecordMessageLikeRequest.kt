package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.common.enums.LikeStatus
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "메시지 추천 상태 기록 요청")
data class RecordMessageLikeRequest(
    @field:Schema(
        description = "누른 뒤의 상태. LIKE 추천, DISLIKE 비추천, NONE 취소",
        example = "LIKE",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val likeStatus: LikeStatus,
)
