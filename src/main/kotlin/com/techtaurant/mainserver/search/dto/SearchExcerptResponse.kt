package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "글의 부제나 본문, 링크 설명, 방, 조직, 사람의 소개에서 발췌한 글자")
data class SearchExcerptResponse(
    @field:Schema(
        description =
            "검색어가 있으면 첫 일치의 앞 40자부터 뒤 90자까지. 없으면 글 본문은 앞 130자, 부제, 링크 설명과 소개는 전체. " +
                "글 본문은 마크다운 기호를 빼고, 부제, 링크 설명과 소개는 적은 그대로 준다",
    )
    val text: String,
    @field:Schema(description = "앞이 잘렸는지 여부")
    val isCutAtStart: Boolean,
    @field:Schema(description = "뒤가 잘렸는지 여부")
    val isCutAtEnd: Boolean,
)
