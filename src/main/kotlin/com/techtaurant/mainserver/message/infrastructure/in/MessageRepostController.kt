package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.message.application.MessageRepostService
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/messages")
class MessageRepostController(
    private val messageRepostService: MessageRepostService,
) : MessageRepostControllerDocs {
    @PostMapping("/{messageId}/repost")
    @ResponseStatus(HttpStatus.CREATED)
    override fun repostMessage(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable messageId: UUID,
    ): ApiResponse<Unit> {
        messageRepostService.repost(messageId, userId)
        return ApiResponse.created(Unit)
    }

    @DeleteMapping("/{messageId}/repost")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun cancelMessageRepost(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable messageId: UUID,
    ) {
        messageRepostService.cancelRepost(messageId, userId)
    }
}
