package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.room.entity.RoomMember
import java.time.Instant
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

    /** 참여한 방의 읽은 위치를 앞으로만 옮기고, 옮겼는지를 준다. */
    fun advanceLastReadAt(
        roomId: UUID,
        userId: UUID,
        lastReadAt: Instant,
    ): Boolean

    fun findTagIdsWithMembers(tagIds: Collection<UUID>): Set<UUID>

    fun countMembersByRoomIds(roomIds: Collection<UUID>): Map<UUID, Long>

    fun findViewerStates(
        userId: UUID,
        roomIds: Collection<UUID>,
    ): List<RoomViewerState>

    /** 참여한 방을 참여한 순서로 모두 준다. 참여한 시각이 같으면 방 id 순이다. */
    fun findJoinedRooms(userId: UUID): List<JoinedRoom>
}

data class RoomViewerState(
    val roomId: UUID,
    val isJoined: Boolean,
    val isMuted: Boolean,
)

data class JoinedRoom(
    val id: UUID,
    val name: String,
    val isMuted: Boolean,
)
