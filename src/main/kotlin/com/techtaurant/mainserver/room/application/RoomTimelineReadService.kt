package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.application.MessageThreadAssembler
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePageCursors
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.room.dto.RoomTimelineEntryResponse
import com.techtaurant.mainserver.room.dto.RoomTimelineResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.enums.RoomTimelineEntryType
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomTimelineRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class RoomTimelineReadService(
    private val roomRepository: RoomRepository,
    private val roomTimelineRepository: RoomTimelineRepository,
    private val messageThreadAssembler: MessageThreadAssembler,
) {
    // 고른 메시지와 거기에 붙이는 답글과 글이 같은 시점의 것이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getRoomMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: String?,
        size: Int,
    ): RoomTimelineResponse {
        roomRepository.findById(roomId) ?: throw ApiException(RoomStatus.ROOM_NOT_FOUND)
        val readCursor = cursor?.let { MessageTimelineCursor.decode(it) }
        if (cursor != null && readCursor == null) {
            return RoomTimelineResponse(
                content = emptyList(),
                previousCursor = null,
                hasPrevious = false,
                nextCursor = null,
                hasNext = false,
                size = 0,
            )
        }

        val foundPositions = roomTimelineRepository.findRootMessages(roomId, viewerId, kinds, readCursor, limit = size + 1)
        val nearestPositions = foundPositions.take(size)
        val readsNext = readCursor?.direction == MessageTimelineDirection.NEXT
        val pagePositions = if (readsNext) nearestPositions else nearestPositions.reversed()
        val pageCursors = MessageTimelinePageCursors.of(readCursor, pagePositions, hasMore = foundPositions.size > size)

        val entries = assembleEntries(pagePositions, viewerId)
        return RoomTimelineResponse(
            content = entries,
            previousCursor = pageCursors.previousCursor,
            hasPrevious = pageCursors.hasPrevious,
            nextCursor = pageCursors.nextCursor,
            hasNext = pageCursors.hasNext,
            size = entries.size,
        )
    }

    private fun assembleEntries(
        positions: List<MessageTimelinePosition>,
        viewerId: UUID?,
    ): List<RoomTimelineEntryResponse> {
        val createdAtByMessageId = positions.associate { it.messageId to it.createdAt }
        return messageThreadAssembler.assemble(positions.map { it.messageId }, viewerId).map { thread ->
            RoomTimelineEntryResponse(
                type = RoomTimelineEntryType.MESSAGE,
                createdAt = createdAtByMessageId.getValue(thread.message.id),
                thread = thread,
            )
        }
    }
}
