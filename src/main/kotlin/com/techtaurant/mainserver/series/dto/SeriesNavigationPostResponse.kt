package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "시리즈 내비게이션에 담긴 글")
data class SeriesNavigationPostResponse(
    @field:Schema(description = "게시물 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val postId: UUID,
    @field:Schema(description = "게시물 제목", example = "CoreDNS 지연이 API 응답시간을 늘린 이유", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "보는 사람에게 보이는 글 중 몇 번째 글인지 (1부터)", example = "4", requiredMode = Schema.RequiredMode.REQUIRED)
    val position: Int,
    @field:Schema(description = "작성 시각(UTC)", example = "2026-12-13T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val createdAt: Instant,
    @field:Schema(description = "읽는 데 걸리는 시간(분). 본문 500자마다 1분으로 올림하며, 빈 본문은 0", example = "7", requiredMode = Schema.RequiredMode.REQUIRED)
    val readingMinutes: Int,
)
