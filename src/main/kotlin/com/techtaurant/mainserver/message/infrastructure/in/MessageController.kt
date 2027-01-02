package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/messages")
class MessageController(
    private val messageWriteService: MessageWriteService,
    private val messageReplyWriteService: MessageReplyWriteService,
) : MessageControllerDocs {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createMessage(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: CreateMessageRequest,
    ): ApiResponse<MessageResponse> = ApiResponse.created(messageWriteService.createMessage(userId, request))

    @PostMapping("/{messageId}/replies")
    @ResponseStatus(HttpStatus.CREATED)
    override fun createMessageReply(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable messageId: UUID,
        @Valid @RequestBody request: CreateMessageReplyRequest,
    ): ApiResponse<MessageResponse> = ApiResponse.created(messageReplyWriteService.createReply(userId, messageId, request))
}
