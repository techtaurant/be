package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.RecordMessageLikeRequest
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface MessageLikeControllerDocs {
    @Operation(
        summary = "메시지 추천 상태 변경",
        description = "메시지나 답글을 추천하거나 비추천합니다. 누른 뒤의 상태를 보내며, 취소는 NONE입니다. 같은 상태를 다시 보내면 바뀌지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "기록 성공")
    @ApiErrorResponses(
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun recordMessageLike(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "메시지나 답글의 ID") messageId: UUID,
        request: RecordMessageLikeRequest,
    ): ApiResponse<Unit>
}
