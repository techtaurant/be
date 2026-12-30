package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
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

    @Operation(
        summary = "답글 목록 조회",
        description =
            "맨 위 메시지면 대화의 답글 전부를, 답글이면 그 아래 답글만 조회합니다. " +
                "부모 바로 뒤에 그 아래 답글이 오고, 부모가 같으면 오래된 답글이 앞입니다. " +
                "차단한 사람의 답글은 자리만 남고 내용이 가려집니다. 알 수 없는 커서를 보내면 빈 쪽을 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        includeValidationError = true,
    )
    fun getMessageReplies(
        @Parameter(description = "메시지나 답글의 ID") messageId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략합니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<MessageResponse>>

    @Operation(
        summary = "답글 묶음 하나 조회",
        description =
            "맨 위 메시지와 답글 미리보기를 방 대화의 thread와 같은 모양으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "없는 메시지, 답글의 ID, 로그인 사용자가 차단한 사람의 메시지, 볼 수 없는 글의 대화는 404이고, 지운 메시지는 410입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        includeValidationError = true,
    )
    fun getMessageThread(
        @Parameter(description = "맨 위 메시지의 ID") messageId: UUID,
        @Parameter(description = "펼칠 답글의 ID. 그 답글까지 모두 담고, 100개를 넘으면 앞 100개만 담습니다") revealedReplyId: UUID?,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<MessageThreadResponse>

    @Operation(
        summary = "메시지 조회 기록",
        description =
            "메시지 주소로 들어오거나 접힌 답글을 펼쳤을 때 조회 수를 1 올립니다. 비로그인 사용자의 조회도 셉니다. " +
                "답글의 ID를 보내면 맨 위 메시지에 셉니다. 같은 사람이 여러 번 열면 여러 번 셉니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 기록 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        messages = [MessageStatus.MESSAGE_NOT_FOUND, MessageStatus.MESSAGE_ALREADY_DELETED],
        includeValidationError = true,
    )
    fun recordMessageView(
        @Parameter(description = "메시지나 답글의 ID") messageId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<Unit>
}
