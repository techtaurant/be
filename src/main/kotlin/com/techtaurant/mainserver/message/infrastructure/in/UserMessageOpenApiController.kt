package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.application.UserMessageReadService
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.UserReplyThreadResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/users")
@Validated
class UserMessageOpenApiController(
    private val userMessageReadService: UserMessageReadService,
) : UserMessageOpenApiControllerDocs {
    @GetMapping("/{userId}/messages")
    override fun getUserMessages(
        @PathVariable userId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<MessageResponse>> =
        ApiResponse.ok(userMessageReadService.getUserMessages(userId, viewerId, cursor, size))

    @GetMapping("/{userId}/replies")
    override fun getUserReplies(
        @PathVariable userId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<UserReplyThreadResponse>> =
        ApiResponse.ok(userMessageReadService.getUserReplies(userId, viewerId, cursor, size))
}
