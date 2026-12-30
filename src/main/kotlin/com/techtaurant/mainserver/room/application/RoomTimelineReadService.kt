package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.application.MessageThreadAssembler
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePageCursors
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.NEXT
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.PREVIOUS
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.dto.FocusedRoomMessageResponse
import com.techtaurant.mainserver.room.dto.RoomReplyNoticeResponse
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

        val foundPositions = findNearestPositions(roomId, viewerId, kinds, readCursor, limit = size + 1)
        val nearestPositions = foundPositions.take(size)
        val readsNext = readCursor?.direction == NEXT
        val pagePositions = if (readsNext) nearestPositions else nearestPositions.reversed()
        val pageCursors =
            MessageTimelinePageCursors.of(readCursor, pagePositions.map { it.position }, hasMore = foundPositions.size > size)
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
            findNearestPositions(roomId, viewerId, kinds, rootPosition.toCursor(PREVIOUS), limit = previousSize + 1)
        val nextPositions = findNearestPositions(roomId, viewerId, kinds, rootPosition.toCursor(NEXT), limit = nextSize + 1)

        val pagePositions =
            previousPositions.take(previousSize).reversed() + RoomTimelinePosition(rootPosition) + nextPositions.take(nextSize)
        val hasPrevious = previousPositions.size > previousSize
        val pageCursors =
            MessageTimelinePageCursors(
                previousCursor = if (hasPrevious) pagePositions.first().position.toCursor(PREVIOUS).encode() else null,
                hasPrevious = hasPrevious,
                nextCursor = pagePositions.last().position.toCursor(NEXT).encode(),
                hasNext = nextPositions.size > nextSize,
            )
        return assembleResponse(pagePositions, pageCursors, viewerId, focusedThread.focusedMessage)
    }

    private fun findNearestPositions(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<RoomTimelinePosition> {
        val messagePositions =
            roomTimelineRepository.findRootMessages(roomId, viewerId, kinds, cursor, limit).map { RoomTimelinePosition(it) }
        // 종류를 고른 대화에는 답글 알림이 없다.
        if (kinds.isNotEmpty()) {
            return messagePositions
        }
        val noticePositions =
            roomTimelineRepository.findReplyNotices(roomId, viewerId, cursor, limit)
                .map { RoomTimelinePosition(it.reply, noticeRootMessageId = it.rootMessageId) }

        // PostgreSQL은 uuid를 부호 없이 비교하지만 UUID.compareTo는 부호 있게 비교하므로 문자열로 견준다.
        val oldestFirst = compareBy<RoomTimelinePosition>({ it.position.createdAt }, { it.position.messageId.toString() })
        val nearestFirst = if (cursor?.direction == MessageTimelineDirection.NEXT) oldestFirst else oldestFirst.reversed()
        return (messagePositions + noticePositions).sortedWith(nearestFirst).take(limit)
    }

    private fun assembleResponse(
        positions: List<RoomTimelinePosition>,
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
        positions: List<RoomTimelinePosition>,
        viewerId: UUID?,
        revealedReplyId: UUID?,
    ): List<RoomTimelineEntryResponse> {
        val (noticePositions, messagePositions) = positions.partition { it.noticeRootMessageId != null }
        val rootMessageIds = messagePositions.map { it.position.messageId }
        val threadById = messageThreadAssembler.assemble(rootMessageIds, viewerId, revealedReplyId).associateBy { it.message.id }
        val replyNoticeByReplyId = assembleReplyNotices(noticePositions, viewerId).associateBy { it.replyMessageId }

        return positions.map { it.position }.mapNotNull { (messageId, createdAt) ->
            val thread = threadById[messageId]
            val replyNotice = replyNoticeByReplyId[messageId]
            when {
                thread != null -> RoomTimelineEntryResponse(RoomTimelineEntryType.MESSAGE, createdAt, thread, replyNotice = null)
                replyNotice != null -> RoomTimelineEntryResponse(RoomTimelineEntryType.REPLY_NOTICE, createdAt, null, replyNotice)
                else -> null
            }
        }
    }

    // 이름과 본문에 차단한 사람을 가리는 규칙이 메시지 응답과 같아야 해서 같은 조립을 거친다.
    private fun assembleReplyNotices(
        noticePositions: List<RoomTimelinePosition>,
        viewerId: UUID?,
    ): List<RoomReplyNoticeResponse> {
        val messageIds = noticePositions.flatMap { listOfNotNull(it.position.messageId, it.noticeRootMessageId) }.distinct()
        val messages = messageRepository.findByIds(messageIds)
        val responseById = messageResponseAssembler.assemble(messages, viewerId).associateBy { it.id }

        return noticePositions.mapNotNull { noticePosition ->
            val reply = responseById[noticePosition.position.messageId] ?: return@mapNotNull null
            val rootMessage = responseById[noticePosition.noticeRootMessageId] ?: return@mapNotNull null
            RoomReplyNoticeResponse(
                replyMessageId = reply.id,
                rootMessageId = rootMessage.id,
                replierName = reply.author.name,
                rootContentPreview = previewOf(rootMessage.content),
            )
        }
    }

    // 이모지 하나가 반으로 잘리지 않게 코드 포인트로 센다.
    private fun previewOf(content: String): String {
        if (content.codePointCount(0, content.length) <= ROOT_CONTENT_PREVIEW_LENGTH) {
            return content
        }
        return content.substring(0, content.offsetByCodePoints(0, ROOT_CONTENT_PREVIEW_LENGTH)) + "…"
    }

    /** 알림 칸은 [position]이 답글의 자리이고 [noticeRootMessageId]가 있다. */
    private data class RoomTimelinePosition(
        val position: MessageTimelinePosition,
        val noticeRootMessageId: UUID? = null,
    )

    private data class FocusedThread(
        val rootPosition: MessageTimelinePosition,
        val focusedMessage: FocusedRoomMessageResponse,
    )

    companion object {
        private const val ROOT_CONTENT_PREVIEW_LENGTH = 40
    }
}
