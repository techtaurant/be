package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "조직 검색 결과")
data class SearchOrganizationResponse(
    @field:Schema(description = "조직 ID")
    val id: UUID,
    @field:Schema(description = "조직 이름")
    val name: String,
    @field:Schema(description = "조직 소개. 검색어가 있으면 그 둘레만 자르고, 없으면 그대로다 (소개가 없으면 null)", nullable = true)
    val excerpt: SearchExcerptResponse?,
    @field:Schema(description = "조직 로고 URL (로고가 없으면 null)", nullable = true)
    val logoUrl: String?,
    @field:Schema(description = "멤버 수", example = "4")
    val memberCount: Long,
    @field:Schema(description = "팔로워 수", example = "812")
    val followerCount: Long,
)
