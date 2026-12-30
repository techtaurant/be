package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface UserMessageOpenApiControllerDocs {
    @Operation(
        summary = "사용자가 올린 메시지 목록",
        description =
            "한 사람이 올린 메시지, 공유한 링크, 줄 댓글을 올린 시각의 최신순으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "글의 대표 메시지, 답글, 지운 메시지, 공개하지 않은 글의 줄 댓글, 로그인 사용자가 차단한 사람의 메시지는 나오지 않습니다. " +
                "없는 사용자이거나 읽을 수 없는 커서를 보내면 빈 쪽을 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        includeValidationError = true,
    )
    fun getUserMessages(
        @Parameter(description = "메시지를 올린 사용자 ID") userId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략합니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<MessageResponse>>
}
