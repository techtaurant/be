package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.room.application.JoinedRoomReadService
import com.techtaurant.mainserver.room.dto.JoinedRoomResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/users/me/rooms")
class JoinedRoomController(
    private val joinedRoomReadService: JoinedRoomReadService,
) : JoinedRoomControllerDocs {
    @GetMapping
    override fun getMyRooms(
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<List<JoinedRoomResponse>> = ApiResponse.ok(joinedRoomReadService.getMyRooms(userId))
}
