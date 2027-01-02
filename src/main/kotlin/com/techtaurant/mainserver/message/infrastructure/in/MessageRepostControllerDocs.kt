package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "메시지", description = "메시지 API")
interface MessageRepostControllerDocs {
    @Operation(
        summary = "메시지 리포스트",
        description = "맨 위 메시지를 내 프로필에 다시 올립니다. 자기 메시지도 올릴 수 있고, 이미 리포스트했으면 바뀌지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "리포스트 성공")
    @ApiErrorResponses(
        messages = [MessageStatus.MESSAGE_REPLY_NOT_REPOSTABLE, MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun repostMessage(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "맨 위 메시지의 ID") messageId: UUID,
    ): ApiResponse<Unit>

    @Operation(
        summary = "메시지 리포스트 취소",
        description = "내 프로필에 다시 올린 메시지를 내립니다. 리포스트하지 않았으면 바뀌지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "취소 성공")
    @ApiErrorResponses(
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun cancelMessageRepost(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "맨 위 메시지의 ID") messageId: UUID,
    )
}
