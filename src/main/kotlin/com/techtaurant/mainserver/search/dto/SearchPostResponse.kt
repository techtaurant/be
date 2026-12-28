package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "글 검색 결과")
data class SearchPostResponse(
    @field:Schema(description = "게시물 ID")
    val id: UUID,
    @field:Schema(description = "게시물 제목")
    val title: String,
    @field:Schema(description = "본문에서 자른 글자 (본문이 비었으면 null)", nullable = true)
    val excerpt: SearchExcerptResponse?,
    @field:Schema(description = "작성자 이름")
    val authorName: String,
    @field:Schema(description = "게시물이 발행된 조직의 이름 (개인 글이면 null)", nullable = true)
    val organizationName: String?,
    @field:Schema(description = "읽는 데 걸리는 시간(분). 전체 본문 500자마다 1분으로 올림하며 빈 본문은 0", example = "9")
    val readingMinutes: Int,
)
