package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.room.application.RoomReadService
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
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
class RoomReadController(
    private val roomReadService: RoomReadService,
) : RoomReadControllerDocs {
    @GetMapping
    override fun getRooms(
        @RequestParam(required = false) keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<RoomResponse>> = ApiResponse.ok(roomReadService.getRooms(keyword, cursor, size))

    @GetMapping("/{roomId}")
    override fun getRoom(
        @PathVariable roomId: UUID,
    ): ApiResponse<RoomResponse> = ApiResponse.ok(roomReadService.getRoom(roomId))
}
