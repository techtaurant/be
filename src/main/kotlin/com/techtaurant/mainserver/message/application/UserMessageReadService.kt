package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.UserReplyPosition
import com.techtaurant.mainserver.message.dto.UserReplyThreadResponse
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class UserMessageReadService(
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    // 고른 메시지와 거기에 붙이는 글이 같은 시점의 것이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getUserMessages(
        userId: UUID,
        viewerId: UUID?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<MessageResponse> {
        val readCursor = cursor?.let { MessageTimelineCursor.decode(it) }?.takeIf { it.direction == MessageTimelineDirection.PREVIOUS }
        if (cursor != null && readCursor == null) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val positions = messageRepository.findUserMessageIds(userId, viewerId, readCursor, limit = size + 1)
        val hasNext = positions.size > size
        val pagePositions = positions.take(size)
        return CursorPageResponse(
            content = getMessageResponses(pagePositions.map { it.messageId }, viewerId),
            nextCursor = if (hasNext) pagePositions.last().toCursor(MessageTimelineDirection.PREVIOUS).encode() else null,
            hasNext = hasNext,
            size = pagePositions.size,
        )
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getUserReplies(
        userId: UUID,
        viewerId: UUID?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<UserReplyThreadResponse> {
        val readCursor = cursor?.let { MessageTimelineCursor.decode(it) }?.takeIf { it.direction == MessageTimelineDirection.PREVIOUS }
        if (cursor != null && readCursor == null) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val positions = messageRepository.findUserReplyIds(userId, viewerId, readCursor, limit = size + 1)
        val hasNext = positions.size > size
        val pagePositions = positions.take(size)
        return CursorPageResponse(
            content = getUserReplyThreads(pagePositions, viewerId),
            nextCursor = if (hasNext) pagePositions.last().reply.toCursor(MessageTimelineDirection.PREVIOUS).encode() else null,
            hasNext = hasNext,
            size = pagePositions.size,
        )
    }

    private fun getUserReplyThreads(
        positions: List<UserReplyPosition>,
        viewerId: UUID?,
    ): List<UserReplyThreadResponse> {
        val ancestorIdsByReplyId = messageRepository.findAncestorReplyIds(positions.map { it.reply.messageId })
        val replyLines = positions.map { ancestorIdsByReplyId[it.reply.messageId].orEmpty() + it.reply.messageId }
        val messageIds = (positions.map { it.rootMessageId } + replyLines.flatten()).distinct()
        val responseById = getMessageResponses(messageIds, viewerId).associateBy { it.id }
        return positions.zip(replyLines) { position, replyIds ->
            UserReplyThreadResponse(
                message = responseById.getValue(position.rootMessageId),
                replies = replyIds.map { responseById.getValue(it) },
            )
        }
    }

    private fun getMessageResponses(
        messageIds: List<UUID>,
        viewerId: UUID?,
    ): List<MessageResponse> {
        val messageById = messageRepository.findByIds(messageIds).associateBy { it.id }
        return messageResponseAssembler.assemble(messageIds.map { messageById.getValue(it) }, viewerId)
    }
}
