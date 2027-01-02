package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.entity.normalizeTagName
import com.techtaurant.mainserver.realtime.application.RoomOnlineCounter
import com.techtaurant.mainserver.room.dto.RoomCursor
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
@Transactional(readOnly = true)
class RoomReadService(
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val roomOnlineCounter: RoomOnlineCounter,
) {
    fun getRooms(
        keyword: String?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<RoomResponse> {
        val roomCursor = cursor?.let { RoomCursor.decode(it) }
        if (cursor != null && roomCursor == null) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val nameKeyword = keyword?.let(::normalizeTagName)?.ifEmpty { null }
        val onlineCountByRoomId = roomOnlineCounter.countOnlineUsersByOnlineRoomIds(Instant.now())
        val foundRooms = roomRepository.findVisibleRoomsWithMemberCount(nameKeyword, roomCursor, onlineCountByRoomId, limit = size + 1)
        val hasNext = foundRooms.size > size
        val pageRooms = foundRooms.take(size)
        val nextCursor =
            if (hasNext) {
                val lastRoom = pageRooms.last()
                RoomCursor(onlineCountByRoomId[lastRoom.room.id] ?: 0, lastRoom.memberCount, lastRoom.room.id).encode()
            } else {
                null
            }

        return CursorPageResponse(
            content = pageRooms.map { RoomResponse.from(it.room, it.memberCount, onlineCountByRoomId[it.room.id] ?: 0) },
            nextCursor = nextCursor,
            hasNext = hasNext,
            size = pageRooms.size,
        )
    }

    fun getRoom(roomId: UUID): RoomResponse {
        val room = roomRepository.findById(roomId) ?: throw ApiException(RoomStatus.ROOM_NOT_FOUND)
        val memberCountByRoomId = roomMemberRepository.countMembersByRoomIds(listOf(roomId))
        val onlineCountByRoomId = roomOnlineCounter.countOnlineUsersByRoomIds(listOf(roomId), Instant.now())
        return RoomResponse.from(room, memberCountByRoomId.getValue(roomId), onlineCountByRoomId.getValue(roomId))
    }
}
