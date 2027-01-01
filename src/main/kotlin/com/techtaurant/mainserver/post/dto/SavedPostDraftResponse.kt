package com.techtaurant.mainserver.post.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "임시 저장 결과")
data class SavedPostDraftResponse(
    @field:Schema(description = "임시 저장 게시물 ID", example = "550e8400-e29b-41d4-a716-446655440000")
    val id: UUID,
    @field:Schema(description = "저장한 시각 (ISO-8601 UTC)", example = "2026-12-25T07:00:00Z")
    val updatedAt: Instant,
)
