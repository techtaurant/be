package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.room.dto.UpdateRoomRequest
import com.techtaurant.mainserver.room.enums.RoomStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "관리자 방", description = "관리자 전용 방 관리 API")
interface AdminRoomControllerDocs {
    @Operation(
        summary = "방 이름 표기와 소개 수정",
        description = "관리자가 보낸 값만 수정합니다. 방 이름의 대소문자를 바꾸면 글, 링크, 메시지에도 새 표기가 보입니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "수정한 방")
    @ApiErrorResponses(
        rooms = [RoomStatus.ROOM_NOT_FOUND, RoomStatus.ROOM_NAME_CHANGE_NOT_ALLOWED],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun updateRoom(
        @Parameter(description = "방 ID", required = true) roomId: UUID,
        @Valid request: UpdateRoomRequest,
    ): ApiResponse<RoomResponse>
}
