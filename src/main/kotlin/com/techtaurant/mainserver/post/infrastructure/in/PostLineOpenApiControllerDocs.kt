package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.post.dto.PostLinesResponse
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "게시물", description = "게시물 API")
interface PostLineOpenApiControllerDocs {
    @Operation(
        summary = "게시물 원문 줄 ID 조회",
        description =
            "게시물 원문을 줄로 나눠 줄마다의 ID와 줄 번호를 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "빈 줄, 제목, 표, 이미지만 있는 줄, 코드 울타리와 mermaid 코드의 줄은 포함하지 않습니다. " +
                "글자가 바뀌지 않은 줄은 게시물을 수정해도 같은 ID를 유지합니다. " +
                "DRAFT/PRIVATE 게시물은 작성자와 공동 저자만 조회할 수 있습니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        posts = [PostStatus.POST_NOT_FOUND, PostStatus.POST_DELETED],
    )
    fun getPostLines(
        @Parameter(description = "게시물 ID") postId: UUID,
        @Parameter(hidden = true) userId: UUID?,
    ): ApiResponse<PostLinesResponse>
}
