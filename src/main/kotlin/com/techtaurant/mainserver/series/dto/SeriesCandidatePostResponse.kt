package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "시리즈에 추가할 수 있는 글 응답")
data class SeriesCandidatePostResponse(
    @field:Schema(description = "글 ID", example = "01234567-89ab-cdef-0123-456789abcdef", requiredMode = Schema.RequiredMode.REQUIRED)
    val postId: UUID,
    @field:Schema(description = "글 제목", example = "Kotlin Coroutine으로 배치 작업 병렬화하기", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "작성자 ID", example = "01234567-89ab-cdef-0123-456789abcdef", requiredMode = Schema.RequiredMode.REQUIRED)
    val authorId: UUID,
    @field:Schema(description = "작성자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val authorName: String,
    @field:Schema(description = "작성 시각(UTC)", example = "2026-12-13T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val createdAt: Instant,
    @field:Schema(description = "이미 이 시리즈에 담겨 있는지 여부", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    val alreadyInSeries: Boolean,
    @field:Schema(description = "이 시리즈를 뺀 다른 시리즈에 담긴 수", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    val otherSeriesCount: Int,
)
