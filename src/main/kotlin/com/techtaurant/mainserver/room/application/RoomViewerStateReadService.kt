package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.room.dto.RoomViewerStateResponse
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class RoomViewerStateReadService(
    private val roomMemberRepository: RoomMemberRepository,
) {
    fun getRoomViewerStates(
        userId: UUID,
        roomIds: List<UUID>,
    ): List<RoomViewerStateResponse> {
        val requestedRoomIds = roomIds.distinct()
        val viewerStateByRoomId = roomMemberRepository.findViewerStates(userId, requestedRoomIds).associateBy { it.roomId }

        return requestedRoomIds.mapNotNull { viewerStateByRoomId[it] }.map(RoomViewerStateResponse::from)
    }
}
