package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.room.application.RoomWriteService
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.room.dto.UpdateRoomRequest
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.ADMIN_API_PREFIX}/rooms")
@Validated
class AdminRoomController(
    private val roomWriteService: RoomWriteService,
) : AdminRoomControllerDocs {
    @PatchMapping("/{roomId}")
    override fun updateRoom(
        @PathVariable roomId: UUID,
        @Valid @RequestBody request: UpdateRoomRequest,
    ): ApiResponse<RoomResponse> = ApiResponse.ok(roomWriteService.updateRoom(roomId, request))
}
