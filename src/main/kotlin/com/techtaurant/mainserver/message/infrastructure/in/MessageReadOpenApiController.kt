package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.message.application.MessageReadService
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/messages")
class MessageReadOpenApiController(
    private val messageReadService: MessageReadService,
) : MessageReadOpenApiControllerDocs {
    @GetMapping("/{messageId}")
    override fun getMessage(
        @PathVariable messageId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<MessageResponse> = ApiResponse.ok(messageReadService.getMessage(messageId, viewerId))
}
