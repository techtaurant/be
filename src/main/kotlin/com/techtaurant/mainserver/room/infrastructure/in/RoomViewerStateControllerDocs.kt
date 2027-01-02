package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.dto.RoomViewerStateResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Size
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface RoomViewerStateControllerDocs {
    @Operation(
        summary = "여러 방의 내 상태 조회",
        description =
            "현재 로그인한 사용자가 방마다 참여 중인지, 알림을 껐는지를 요청한 순서로 돌려줍니다. " +
                "같은 방을 되풀이해 보내면 한 번만 답하고, 없는 방은 빠집니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    fun getRoomViewerStates(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조회할 방 ID 목록 (되풀이한 ID도 세어 최대 100개)") @Size(max = 100) roomIds: List<UUID>,
    ): ApiResponse<List<RoomViewerStateResponse>>
}
