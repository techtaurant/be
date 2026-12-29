package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.room.application.RoomTimelineReadService
import com.techtaurant.mainserver.room.dto.RoomTimelineResponse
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
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/rooms")
@Validated
class RoomTimelineController(
    private val roomTimelineReadService: RoomTimelineReadService,
) : RoomTimelineControllerDocs {
    @GetMapping("/{roomId}/messages")
    override fun getRoomMessages(
        @PathVariable roomId: UUID,
        @RequestParam(required = false) kinds: List<MessageKind>?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) aroundMessageId: UUID?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<RoomTimelineResponse> =
        ApiResponse.ok(roomTimelineReadService.getRoomMessages(roomId, viewerId, kinds.orEmpty(), cursor, aroundMessageId, size))
}
