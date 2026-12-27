package com.techtaurant.mainserver.post.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "게시물 원문 줄 목록 응답")
data class PostLinesResponse(
    @field:Schema(description = "줄 목록을 만든 본문의 수정일 (게시물 상세의 updatedAt과 같은 값)")
    val postUpdatedAt: Instant,
    @field:Schema(description = "id를 받은 줄 목록 (줄 번호 순서, 본문이 비었으면 빈 배열)")
    val lines: List<PostLineResponse>,
)
