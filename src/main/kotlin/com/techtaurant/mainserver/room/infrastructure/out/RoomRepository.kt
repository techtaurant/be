package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.room.dto.RoomCursor
import com.techtaurant.mainserver.room.entity.Room
import java.util.UUID

interface RoomRepository {
    fun findById(roomId: UUID): Room?

    fun updateRoom(
        roomId: UUID,
        name: String?,
        description: String?,
    )

    fun countByIds(roomIds: Collection<UUID>): Int

    fun findVisibleRoomsWithMemberCount(
        keyword: String?,
        cursor: RoomCursor?,
        onlineCountByRoomId: Map<UUID, Int>,
        limit: Int,
    ): List<RoomWithMemberCount>
}

data class RoomWithMemberCount(
    val room: Room,
    val memberCount: Long,
)
