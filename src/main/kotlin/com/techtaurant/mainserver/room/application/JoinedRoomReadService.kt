package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.room.dto.JoinedRoomResponse
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomUnreadCountRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
// 알림을 껐는지와 안 읽은 수가 같은 시점의 것이어야 한다.
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class JoinedRoomReadService(
    private val roomMemberRepository: RoomMemberRepository,
    private val roomUnreadCountRepository: RoomUnreadCountRepository,
) {
    fun getMyRooms(userId: UUID): List<JoinedRoomResponse> {
        val joinedRooms = roomMemberRepository.findJoinedRooms(userId)
        val unreadCountByRoomId = roomUnreadCountRepository.countUnreadMessagesByRoomId(userId)

        return joinedRooms.map { JoinedRoomResponse.from(it, unreadCount = unreadCountByRoomId[it.id] ?: 0) }
    }
}
