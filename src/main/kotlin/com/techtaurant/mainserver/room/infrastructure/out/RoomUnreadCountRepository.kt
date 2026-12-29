package com.techtaurant.mainserver.room.infrastructure.out

import java.util.UUID

interface RoomUnreadCountRepository {
    /** 참여한 방마다 안 읽은 맨 위 메시지를 100개까지 센다. 알림을 끈 방은 넣지 않는다. */
    fun countUnreadMessagesByRoomId(userId: UUID): Map<UUID, Int>
}
