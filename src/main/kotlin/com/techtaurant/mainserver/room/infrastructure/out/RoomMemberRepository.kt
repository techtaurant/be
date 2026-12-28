package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.room.entity.RoomMember
import java.util.UUID

interface RoomMemberRepository {
    fun insertIfAbsent(roomMembers: List<RoomMember>)

    fun join(roomMember: RoomMember)

    fun leave(
        roomId: UUID,
        userId: UUID,
    )

    fun mute(roomMember: RoomMember)

    fun unmute(
        roomId: UUID,
        userId: UUID,
    )

    fun findTagIdsWithMembers(tagIds: Collection<UUID>): Set<UUID>

    fun countMembersByRoomIds(roomIds: Collection<UUID>): Map<UUID, Long>

    fun findViewerStates(
        userId: UUID,
        roomIds: Collection<UUID>,
    ): List<RoomViewerState>
}

data class RoomViewerState(
    val roomId: UUID,
    val isJoined: Boolean,
    val isMuted: Boolean,
)
