package com.techtaurant.mainserver.search.dto

import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "사람 검색 결과")
data class SearchUserResponse(
    @field:Schema(description = "사람 요약 정보")
    val user: UserSummaryResponse,
    @field:Schema(description = "사람의 소개. 검색어가 있으면 그 둘레만 자르고, 없으면 그대로다 (소개가 없으면 null)", nullable = true)
    val excerpt: SearchExcerptResponse?,
    @field:Schema(description = "팔로워 수", example = "1204")
    val followerCount: Long,
)
