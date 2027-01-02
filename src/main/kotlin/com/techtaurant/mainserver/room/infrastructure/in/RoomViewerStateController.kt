package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.room.application.RoomViewerStateReadService
import com.techtaurant.mainserver.room.dto.RoomViewerStateResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/rooms")
@Validated
class RoomViewerStateController(
    private val roomViewerStateReadService: RoomViewerStateReadService,
) : RoomViewerStateControllerDocs {
    @GetMapping("/me/states")
    override fun getRoomViewerStates(
        @AuthenticationPrincipal userId: UUID,
        @RequestParam @Size(max = 100) roomIds: List<UUID>,
    ): ApiResponse<List<RoomViewerStateResponse>> = ApiResponse.ok(roomViewerStateReadService.getRoomViewerStates(userId, roomIds))
}
