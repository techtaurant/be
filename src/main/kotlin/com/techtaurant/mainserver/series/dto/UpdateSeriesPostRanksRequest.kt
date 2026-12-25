package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

@Schema(description = "시리즈 글 순서 변경 요청")
data class UpdateSeriesPostRanksRequest(
    @field:NotEmpty(message = "순서를 바꿀 글을 하나 이상 보내야 합니다")
    @field:Size(max = 100, message = "한 번에 최대 100개까지 순서를 바꿀 수 있습니다")
    @field:Valid
    @field:Schema(
        description = "순서를 바꾼 글과 그 글의 새 rank 목록. 바꾸지 않은 글은 보내지 않으며, 같은 글을 두 번 보내면 400을 반환합니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postRanks: List<SeriesPostRankRequest>,
)
