package com.techtaurant.mainserver.room.infrastructure.out

import java.util.UUID

interface RoomUnreadCountRepository {
    /** 참여한 방마다 안 읽은 맨 위 메시지를 100개까지 센다. 알림을 끈 방은 넣지 않는다. */
    fun countUnreadMessagesByRoomId(userId: UUID): Map<UUID, Int>

    /** 방과 사용자의 짝마다 위와 같은 규칙으로 센다. 참여하지 않았거나 알림을 끈 짝은 넣지 않는다. */
    fun countUnreadMessages(
        roomIds: Collection<UUID>,
        userIds: Collection<UUID>,
    ): List<RoomUnreadCount>
}

data class RoomUnreadCount(
    val roomId: UUID,
    val userId: UUID,
    val unreadCount: Int,
)
