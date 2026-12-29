package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.room.application.RoomInfoReadService
import com.techtaurant.mainserver.room.dto.RoomInfoResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/rooms")
class RoomInfoController(
    private val roomInfoReadService: RoomInfoReadService,
) : RoomInfoControllerDocs {
    @GetMapping("/{roomId}/info")
    override fun getRoomInfo(
        @PathVariable roomId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<RoomInfoResponse> = ApiResponse.ok(roomInfoReadService.getRoomInfo(roomId, viewerId))
}
