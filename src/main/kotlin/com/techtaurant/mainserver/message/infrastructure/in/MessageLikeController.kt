package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.dto.RecordMessageLikeRequest
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/messages")
class MessageLikeController(
    private val messageLikeLogService: MessageLikeLogService,
) : MessageLikeControllerDocs {
    @PostMapping("/{messageId}/like")
    override fun recordMessageLike(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable messageId: UUID,
        @RequestBody request: RecordMessageLikeRequest,
    ): ApiResponse<Unit> {
        messageLikeLogService.recordLike(messageId, userId, request.likeStatus)
        return ApiResponse.ok(Unit)
    }
}
