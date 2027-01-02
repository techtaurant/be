package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.application.FeedReadService
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/feed")
@Validated
class FeedOpenApiController(
    private val feedReadService: FeedReadService,
) : FeedOpenApiControllerDocs {
    @GetMapping("/messages")
    override fun getFeedMessages(
        @AuthenticationPrincipal viewerId: UUID?,
        @RequestParam(required = false) kinds: List<MessageKind>?,
        @RequestParam(defaultValue = "LATEST") sort: FeedSortType,
        @RequestParam(defaultValue = "ALL") period: FeedPeriod,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<FeedMessageResponse>> =
        ApiResponse.ok(feedReadService.getFeedMessages(viewerId, kinds, sort, period, cursor, size))
}
