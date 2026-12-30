package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "글 검색 결과")
data class SearchPostResponse(
    @field:Schema(description = "게시물 ID")
    val id: UUID,
    @field:Schema(description = "게시물 제목")
    val title: String,
    @field:Schema(
        description =
            "부제가 있고 제목이나 부제에 검색어가 있으면 부제를 보여 준다. " +
                "그 외에는 본문 평문의 일치 부분, 부제 전체, 본문 평문 앞 130자 순으로 고른다. 부제와 본문 평문이 모두 없으면 null",
        nullable = true,
    )
    val excerpt: SearchExcerptResponse?,
    @field:Schema(description = "작성자 이름")
    val authorName: String,
    @field:Schema(description = "게시물이 발행된 조직의 이름 (개인 글이면 null)", nullable = true)
    val organizationName: String?,
    @field:Schema(description = "읽는 데 걸리는 시간(분). 전체 본문 500자마다 1분으로 올림하며 빈 본문은 0", example = "9")
    val readingMinutes: Int,
)
