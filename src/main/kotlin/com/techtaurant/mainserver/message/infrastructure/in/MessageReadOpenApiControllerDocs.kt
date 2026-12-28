package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface MessageReadOpenApiControllerDocs {
    @Operation(
        summary = "메시지 한 건 조회",
        description =
            "메시지나 답글 하나를 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "로그인 사용자가 차단한 사람의 메시지와 그 아래의 답글은 없는 메시지와 같은 404입니다. " +
                "지운 메시지나 답글과 그 아래의 모든 답글은 410입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        includeValidationError = true,
    )
    fun getMessage(
        @Parameter(description = "메시지나 답글의 ID") messageId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<MessageResponse>
}
