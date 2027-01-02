package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "한 종류의 검색 결과 묶음")
data class SearchResultGroupResponse<T>(
    @field:Schema(description = "맞는 결과 전체의 수 (보여 주지 않는 결과는 세지 않는다)", example = "5")
    val totalCount: Int,
    @field:Schema(description = "앞 3개 (없으면 빈 배열)")
    val content: List<T>,
)
