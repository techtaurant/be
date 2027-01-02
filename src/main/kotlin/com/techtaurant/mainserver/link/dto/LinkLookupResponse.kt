package com.techtaurant.mainserver.link.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "주소로 링크 찾기 응답")
data class LinkLookupResponse(
    @field:Schema(description = "정규화한 링크 주소", example = "https://postgresql.org/docs/18/release-18.html")
    val canonicalUrl: String,
    @field:Schema(description = "이미 등록된 링크 (없으면 null)", nullable = true)
    val link: LinkSummaryResponse?,
)
