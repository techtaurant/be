package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.room.dto.MarkRoomReadRequest
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface RoomMembershipControllerDocs {
    @Operation(
        summary = "방 참여",
        description = "현재 로그인한 사용자가 방에 참여합니다. 이미 참여 중이어도 같은 응답을 돌려줍니다. 나가기 전에 끈 알림은 다시 참여해도 꺼져 있습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "방 참여 성공")
    @ApiErrorResponses(
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun joinRoom(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "방 ID") roomId: UUID,
    ): ApiResponse<Unit>

    @Operation(summary = "방 나가기", description = "현재 로그인한 사용자가 방에서 나갑니다. 참여하지 않은 방이어도 성공으로 처리합니다")
    @SwaggerApiResponse(responseCode = "204", description = "방 나가기 성공")
    @ApiErrorResponses(rooms = [RoomStatus.ROOM_NOT_FOUND], includeAuthenticationErrors = true, includeValidationError = true)
    fun leaveRoom(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "방 ID") roomId: UUID,
    )

    @Operation(summary = "방 알림 끄기", description = "현재 로그인한 사용자가 방의 알림을 끕니다. 참여하지 않은 방의 알림도 끌 수 있습니다")
    @SwaggerApiResponse(responseCode = "201", description = "방 알림 끄기 성공")
    @ApiErrorResponses(
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun muteRoom(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "방 ID") roomId: UUID,
    ): ApiResponse<Unit>

    @Operation(summary = "방 알림 켜기", description = "현재 로그인한 사용자가 방의 알림을 다시 켭니다. 알림을 끄지 않은 방이어도 성공으로 처리합니다")
    @SwaggerApiResponse(responseCode = "204", description = "방 알림 켜기 성공")
    @ApiErrorResponses(rooms = [RoomStatus.ROOM_NOT_FOUND], includeAuthenticationErrors = true, includeValidationError = true)
    fun unmuteRoom(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "방 ID") roomId: UUID,
    )

    @Operation(
        summary = "방 읽음 처리",
        description =
            "현재 로그인한 사용자가 방을 어디까지 읽었는지 옮깁니다. 이미 읽은 메시지보다 앞의 메시지를 보내면 그대로 둡니다. " +
                "참여하지 않은 방이어도 성공으로 처리합니다. 지운 메시지의 ID도 받습니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "방 읽음 처리 성공")
    @ApiErrorResponses(
        messages = [MessageStatus.MESSAGE_NOT_FOUND],
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun markRoomRead(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "방 ID") roomId: UUID,
        request: MarkRoomReadRequest,
    )
}
