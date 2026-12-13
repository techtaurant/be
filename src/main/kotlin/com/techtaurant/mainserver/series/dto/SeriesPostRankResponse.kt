package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "시리즈 글 하나의 현재 순서")
data class SeriesPostRankResponse(
    @field:Schema(description = "글 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val postId: UUID,
    @field:Schema(
        description = "LexoRank 형식의 현재 순서. 순서를 바꿀 때 옮길 자리의 앞뒤 글 rank 사이 값을 계산하는 데 씁니다",
        example = "0|hzzzzz:",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val rank: String,
)
