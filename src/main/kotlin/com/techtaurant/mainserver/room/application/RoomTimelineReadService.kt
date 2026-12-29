package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.application.MessageThreadAssembler
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePageCursors
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.NEXT
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.PREVIOUS
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.dto.FocusedRoomMessageResponse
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
    private val messageRepository: MessageRepository,
    private val messageThreadAssembler: MessageThreadAssembler,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    // 고른 메시지와 거기에 붙이는 답글과 글이 같은 시점의 것이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getRoomMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: String?,
        aroundMessageId: UUID?,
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
                focusedMessage = null,
            )
        }

        val focusedThread =
            if (cursor == null && aroundMessageId != null) findFocusedThread(roomId, viewerId, kinds, aroundMessageId) else null
        if (focusedThread != null && !focusedThread.focusedMessage.isHiddenByFilter) {
            return getMessagesAround(roomId, viewerId, kinds, focusedThread, size)
        }

        val foundPositions = roomTimelineRepository.findRootMessages(roomId, viewerId, kinds, readCursor, limit = size + 1)
        val nearestPositions = foundPositions.take(size)
        val readsNext = readCursor?.direction == NEXT
        val pagePositions = if (readsNext) nearestPositions else nearestPositions.reversed()
        val pageCursors = MessageTimelinePageCursors.of(readCursor, pagePositions, hasMore = foundPositions.size > size)
        return assembleResponse(pagePositions, pageCursors, viewerId, focusedThread?.focusedMessage)
    }

    private fun findFocusedThread(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        messageId: UUID,
    ): FocusedThread? {
        val messageWithAncestors = messageRepository.findWithAncestorsById(messageId)
        val message = messageWithAncestors.find { it.id == messageId } ?: return null
        if (messageWithAncestors.any { it.deletedAt != null }) {
            return null
        }
        val rootMessage = messageWithAncestors.single { it.parentMessageId == null }
        val rootPosition = roomTimelineRepository.findRootMessage(roomId, viewerId, rootMessage.id!!) ?: return null

        val messageResponse = messageResponseAssembler.assemble(listOf(message), viewerId).single()
        val focusedMessage =
            FocusedRoomMessageResponse(
                id = messageId,
                rootMessageId = rootPosition.messageId,
                authorName = messageResponse.author.name,
                content = messageResponse.content,
                isBanned = messageResponse.isBanned,
                isHiddenByFilter = kinds.isNotEmpty() && rootMessage.kind !in kinds,
            )
        return FocusedThread(rootPosition, focusedMessage)
    }

    private fun getMessagesAround(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        focusedThread: FocusedThread,
        size: Int,
    ): RoomTimelineResponse {
        val rootPosition = focusedThread.rootPosition
        val previousSize = size / 2
        val nextSize = size - previousSize - 1
        val previousPositions =
            roomTimelineRepository.findRootMessages(roomId, viewerId, kinds, rootPosition.toCursor(PREVIOUS), limit = previousSize + 1)
        val nextPositions =
            roomTimelineRepository.findRootMessages(roomId, viewerId, kinds, rootPosition.toCursor(NEXT), limit = nextSize + 1)

        val pagePositions = previousPositions.take(previousSize).reversed() + rootPosition + nextPositions.take(nextSize)
        val hasPrevious = previousPositions.size > previousSize
        val pageCursors =
            MessageTimelinePageCursors(
                previousCursor = if (hasPrevious) pagePositions.first().toCursor(PREVIOUS).encode() else null,
                hasPrevious = hasPrevious,
                nextCursor = pagePositions.last().toCursor(NEXT).encode(),
                hasNext = nextPositions.size > nextSize,
            )
        return assembleResponse(pagePositions, pageCursors, viewerId, focusedThread.focusedMessage)
    }

    private fun assembleResponse(
        positions: List<MessageTimelinePosition>,
        pageCursors: MessageTimelinePageCursors,
        viewerId: UUID?,
        focusedMessage: FocusedRoomMessageResponse?,
    ): RoomTimelineResponse {
        val entries = assembleEntries(positions, viewerId, focusedMessage?.id)
        return RoomTimelineResponse(
            content = entries,
            previousCursor = pageCursors.previousCursor,
            hasPrevious = pageCursors.hasPrevious,
            nextCursor = pageCursors.nextCursor,
            hasNext = pageCursors.hasNext,
            size = entries.size,
            focusedMessage = focusedMessage,
        )
    }

    private fun assembleEntries(
        positions: List<MessageTimelinePosition>,
        viewerId: UUID?,
        revealedReplyId: UUID?,
    ): List<RoomTimelineEntryResponse> {
        val createdAtByMessageId = positions.associate { it.messageId to it.createdAt }
        return messageThreadAssembler.assemble(positions.map { it.messageId }, viewerId, revealedReplyId).map { thread ->
            RoomTimelineEntryResponse(
                type = RoomTimelineEntryType.MESSAGE,
                createdAt = createdAtByMessageId.getValue(thread.message.id),
                thread = thread,
            )
        }
    }

    private data class FocusedThread(
        val rootPosition: MessageTimelinePosition,
        val focusedMessage: FocusedRoomMessageResponse,
    )
}
