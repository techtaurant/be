package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.dto.JoinedRoomResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface JoinedRoomControllerDocs {
    @Operation(
        summary = "내가 참여한 방 목록 조회",
        description =
            "현재 로그인한 사용자가 참여한 방을 참여한 순서로 모두 조회합니다. 방마다 안 읽은 메시지 수를 100까지 셉니다. " +
                "알림을 끈 방은 목록에 남고 수는 0입니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true)
    fun getMyRooms(
        @Parameter(hidden = true) userId: UUID,
    ): ApiResponse<List<JoinedRoomResponse>>
}
