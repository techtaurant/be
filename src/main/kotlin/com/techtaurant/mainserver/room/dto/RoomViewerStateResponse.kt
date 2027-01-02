package com.techtaurant.mainserver.room.dto

import com.techtaurant.mainserver.room.infrastructure.out.RoomViewerState
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "방의 로그인 사용자 상태 응답")
data class RoomViewerStateResponse(
    @field:Schema(description = "방 ID")
    val roomId: UUID,
    @field:Schema(description = "로그인한 사용자가 지금 참여 중인지 여부. 나갔거나 참여한 적이 없으면 false")
    val isJoined: Boolean,
    @field:Schema(description = "로그인한 사용자가 이 방의 알림을 껐는지 여부. 참여하지 않은 방도 true일 수 있음")
    val isMuted: Boolean,
) {
    companion object {
        fun from(viewerState: RoomViewerState): RoomViewerStateResponse =
            RoomViewerStateResponse(
                roomId = viewerState.roomId,
                isJoined = viewerState.isJoined,
                isMuted = viewerState.isMuted,
            )
    }
}
