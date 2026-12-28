package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "검색어 둘레를 자른 한 줄 글자")
data class SearchExcerptResponse(
    @field:Schema(description = "마크다운 기호를 뺀 글자. 검색어가 있으면 첫 일치의 앞 40자부터 뒤 90자까지, 없으면 앞 130자")
    val text: String,
    @field:Schema(description = "앞이 잘렸는지 여부")
    val isCutAtStart: Boolean,
    @field:Schema(description = "뒤가 잘렸는지 여부")
    val isCutAtEnd: Boolean,
)
