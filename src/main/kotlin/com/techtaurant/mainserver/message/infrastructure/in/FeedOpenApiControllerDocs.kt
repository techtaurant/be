package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "홈 피드", description = "홈 피드 API")
interface FeedOpenApiControllerDocs {
    @Operation(
        summary = "홈 추천 피드 조회",
        description =
            "모든 방의 메시지, 링크, 줄 댓글, 블로그 글을 올린 시각의 최신순으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "답글, 지운 메시지, 공개하지 않은 글의 메시지, 로그인 사용자가 차단한 사람의 메시지는 나오지 않습니다. " +
                "읽을 수 없는 커서를 보내면 빈 쪽을 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        includeValidationError = true,
    )
    fun getFeedMessages(
        @Parameter(hidden = true) viewerId: UUID?,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략합니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<FeedMessageResponse>>
}
