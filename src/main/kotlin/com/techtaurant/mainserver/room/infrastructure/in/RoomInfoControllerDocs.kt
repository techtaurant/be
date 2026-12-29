package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.dto.RoomInfoResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface RoomInfoControllerDocs {
    @Operation(
        summary = "방 정보 조회",
        description =
            "방의 링크 수와 글 수, 최근에 이야기한 사람을 조회합니다. 글 수는 요청한 사람이 글 목록에서 볼 수 있는 글만 세고, " +
                "최근에 이야기한 사람에는 로그인 사용자가 차단한 사람이 빠집니다. 비로그인 사용자도 조회할 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "방 정보 조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        includeValidationError = true,
    )
    fun getRoomInfo(
        @Parameter(description = "방 ID") roomId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<RoomInfoResponse>
}
