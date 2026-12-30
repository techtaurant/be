package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "링크 검색 결과")
data class SearchLinkResponse(
    @field:Schema(description = "링크 ID", example = "0197a1c0-646e-7109-94b5-6a313cc55af1", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "링크 제목", example = "PostgreSQL 18 릴리스 노트", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "링크 설명. 검색어가 있으면 첫 일치의 앞 40자와 뒤 90자까지 보여 준다. 설명이 없으면 null", nullable = true)
    val excerpt: SearchExcerptResponse?,
    @field:Schema(
        description = "같은 링크인지 비교하는 정규화한 주소",
        example = "https://postgresql.org/docs/18/release-18.html",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val canonicalUrl: String,
)
