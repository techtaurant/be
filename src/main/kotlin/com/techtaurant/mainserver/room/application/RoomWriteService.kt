package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.entity.normalizeTagName
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.room.dto.UpdateRoomRequest
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class RoomWriteService(
    private val roomRepository: RoomRepository,
    private val tagRepository: TagRepository,
    private val roomReadService: RoomReadService,
) {
    @Transactional
    fun updateRoom(
        roomId: UUID,
        request: UpdateRoomRequest,
    ): RoomResponse {
        val name = request.name?.let(::normalizeTagName)
        if (name != null) {
            validateRoomName(roomId, name)
        }
        if (name != null || request.description != null) {
            roomRepository.updateRoom(roomId, name, request.description)
        }
        return roomReadService.getRoom(roomId)
    }

    private fun validateRoomName(
        roomId: UUID,
        name: String,
    ) {
        val room = roomRepository.findById(roomId) ?: throw ApiException(RoomStatus.ROOM_NOT_FOUND)
        // PostgreSQL의 lower와 발행 시 쓰는 Kotlin의 lowercase는 일부 문자를 다르게 변환한다.
        if (room.name.lowercase() != name.lowercase() || tagRepository.findByNameIgnoreCaseIn(listOf(name)).none { it.id == roomId }) {
            throw ApiException(RoomStatus.ROOM_NAME_CHANGE_NOT_ALLOWED)
        }
    }
}
