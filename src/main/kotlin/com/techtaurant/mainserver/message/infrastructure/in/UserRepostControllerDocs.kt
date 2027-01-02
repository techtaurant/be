package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.MessageResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface UserRepostControllerDocs {
    @Operation(
        summary = "내가 리포스트한 메시지 목록",
        description =
            "내가 리포스트한 메시지를 리포스트한 시각의 최신순으로 조회합니다. " +
                "지운 메시지, 차단한 사람의 메시지, 공개하지 않은 글의 메시지는 나오지 않습니다. 읽을 수 없는 커서를 보내면 빈 쪽을 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun getMyReposts(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략합니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<MessageResponse>>
}
