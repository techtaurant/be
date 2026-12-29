package com.techtaurant.mainserver.room.dto

import com.techtaurant.mainserver.room.infrastructure.out.JoinedRoom
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "참여한 방 응답")
data class JoinedRoomResponse(
    @field:Schema(description = "방 ID")
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL")
    val name: String,
    @field:Schema(description = "로그인한 사용자가 이 방의 알림을 껐는지 여부")
    val isMuted: Boolean,
    @field:Schema(description = "안 읽은 맨 위 메시지 수. 100까지만 세며, 알림을 끈 방은 0", example = "3", minimum = "0", maximum = "100")
    val unreadCount: Int,
) {
    companion object {
        fun from(
            joinedRoom: JoinedRoom,
            unreadCount: Int,
        ): JoinedRoomResponse =
            JoinedRoomResponse(
                id = joinedRoom.id,
                name = joinedRoom.name,
                isMuted = joinedRoom.isMuted,
                unreadCount = unreadCount,
            )
    }
}
