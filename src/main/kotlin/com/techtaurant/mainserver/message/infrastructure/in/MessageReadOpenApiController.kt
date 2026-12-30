package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.application.MessageReadService
import com.techtaurant.mainserver.message.application.MessageReplyReadService
import com.techtaurant.mainserver.message.application.MessageViewService
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/messages")
@Validated
class MessageReadOpenApiController(
    private val messageReadService: MessageReadService,
    private val messageReplyReadService: MessageReplyReadService,
    private val messageViewService: MessageViewService,
) : MessageReadOpenApiControllerDocs {
    @GetMapping("/{messageId}")
    override fun getMessage(
        @PathVariable messageId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<MessageResponse> = ApiResponse.ok(messageReadService.getMessage(messageId, viewerId))

    @GetMapping("/{messageId}/replies")
    override fun getMessageReplies(
        @PathVariable messageId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<MessageResponse>> =
        ApiResponse.ok(messageReplyReadService.getMessageReplies(messageId, viewerId, cursor, size))

    @GetMapping("/{messageId}/thread")
    override fun getMessageThread(
        @PathVariable messageId: UUID,
        @RequestParam(required = false) revealedReplyId: UUID?,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<MessageThreadResponse> = ApiResponse.ok(messageReadService.getMessageThread(messageId, viewerId, revealedReplyId))

    @PostMapping("/{messageId}/view-logs")
    override fun recordMessageView(
        @PathVariable messageId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<Unit> {
        messageViewService.recordView(messageId, viewerId)
        return ApiResponse.ok(Unit)
    }
}
