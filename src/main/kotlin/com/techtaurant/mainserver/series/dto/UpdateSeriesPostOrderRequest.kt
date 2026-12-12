package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "시리즈 글 순서 변경 요청")
data class UpdateSeriesPostOrderRequest(
    @field:Schema(
        description = "시리즈에 담긴 글 ID 전부를 새 순서대로 나열한 목록. 담긴 글과 집합이 다르거나 같은 ID가 겹치면 409를 반환합니다",
        example = "[\"01234567-89ab-cdef-0123-456789abcdef\"]",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postIds: List<UUID>,
)
