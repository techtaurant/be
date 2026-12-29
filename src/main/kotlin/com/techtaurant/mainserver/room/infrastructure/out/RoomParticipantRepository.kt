package com.techtaurant.mainserver.room.infrastructure.out

import java.util.UUID

interface RoomParticipantRepository {
    /** 방에서 볼 수 있는 메시지나 답글을 마지막으로 쓴 시각이 최근인 순서로 사람의 id를 준다. */
    fun findRecentParticipantIds(
        roomId: UUID,
        viewerId: UUID?,
        limit: Int,
    ): List<UUID>
}
