package com.techtaurant.mainserver.link.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "링크 요약 응답")
data class LinkSummaryResponse(
    @field:Schema(description = "링크 ID")
    val id: UUID,
    @field:Schema(description = "제목")
    val title: String,
    @field:Schema(description = "정규화한 링크 주소", example = "https://postgresql.org/docs/18/release-18.html")
    val canonicalUrl: String,
)
