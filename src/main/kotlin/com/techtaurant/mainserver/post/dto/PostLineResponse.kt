package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.application.PostLine
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "게시물 원문 줄 응답")
data class PostLineResponse(
    @field:Schema(description = "줄 ID (같은 글자의 줄은 위에서부터 순번이 붙는다)", example = "a8ea50b2-1")
    val id: String,
    @field:Schema(description = "원문의 줄 번호 (1부터 시작)", example = "3")
    val lineNumber: Int,
    @field:Schema(description = "울타리 코드 안의 줄인지 여부")
    val isCode: Boolean,
) {
    companion object {
        fun from(postLine: PostLine): PostLineResponse =
            PostLineResponse(
                id = postLine.id,
                lineNumber = postLine.lineNumber,
                isCode = postLine.isCode,
            )
    }
}
