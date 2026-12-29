package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.room.application.RoomMembershipService
import com.techtaurant.mainserver.room.dto.MarkRoomReadRequest
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/rooms/{roomId}")
@Validated
class RoomMembershipController(
    private val roomMembershipService: RoomMembershipService,
) : RoomMembershipControllerDocs {
    @PostMapping("/join")
    @ResponseStatus(HttpStatus.CREATED)
    override fun joinRoom(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable roomId: UUID,
    ): ApiResponse<Unit> {
        roomMembershipService.joinRoom(userId, roomId)
        return ApiResponse.created(Unit)
    }

    @DeleteMapping("/join")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun leaveRoom(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable roomId: UUID,
    ) {
        roomMembershipService.leaveRoom(userId, roomId)
    }

    @PostMapping("/mute")
    @ResponseStatus(HttpStatus.CREATED)
    override fun muteRoom(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable roomId: UUID,
    ): ApiResponse<Unit> {
        roomMembershipService.muteRoom(userId, roomId)
        return ApiResponse.created(Unit)
    }

    @DeleteMapping("/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun unmuteRoom(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable roomId: UUID,
    ) {
        roomMembershipService.unmuteRoom(userId, roomId)
    }

    @PatchMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun markRoomRead(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable roomId: UUID,
        @RequestBody request: MarkRoomReadRequest,
    ) {
        roomMembershipService.markRoomRead(userId, roomId, request.lastReadMessageId)
    }
}
