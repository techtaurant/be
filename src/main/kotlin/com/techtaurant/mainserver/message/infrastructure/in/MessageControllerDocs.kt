package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface MessageControllerDocs {
    @Operation(
        summary = "메시지 작성",
        description = "고른 방에 메시지 하나를 올립니다. 참여하지 않은 방에도 올릴 수 있고, 올려도 그 방에 참여하지는 않습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "작성 성공")
    @ApiErrorResponses(
        messages = [MessageStatus.MESSAGE_CONTENT_REQUIRED, MessageStatus.MESSAGE_ROOM_NOT_FOUND],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun createMessage(
        @Parameter(hidden = true) userId: UUID,
        @Valid request: CreateMessageRequest,
    ): ApiResponse<MessageResponse>
}
