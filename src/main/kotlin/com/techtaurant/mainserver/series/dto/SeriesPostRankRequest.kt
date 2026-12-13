package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.common.lexorank.LexoRank
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID

@Schema(description = "시리즈 글 하나의 새 순서")
data class SeriesPostRankRequest(
    @field:Schema(
        description = "순서를 바꿀 글 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postId: UUID,
    @field:Size(max = 255, message = "rank는 255자 이하여야 합니다")
    @field:Pattern(regexp = LexoRank.PATTERN, message = "rank는 LexoRank 형식(예: 0|hzzzzz:)이어야 합니다")
    @field:Schema(
        description =
            "LexoRank 형식의 새 순서(`버킷|정수부 6자리:소수부`, 0-9a-z). 보통 옮길 자리의 앞뒤 글 rank 사이 값을 LexoRank 라이브러리로 계산해 보냅니다. " +
                "다른 글과 같아도 되며, 같으면 글 ID 순으로 정렬합니다",
        example = "0|hzzzzz:i",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val rank: String,
)
