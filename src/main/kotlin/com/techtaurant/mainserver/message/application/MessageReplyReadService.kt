package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageReplyReadService(
    private val messageAccessService: MessageAccessService,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    fun getMessageReplies(
        messageId: UUID,
        viewerId: UUID?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<MessageResponse> {
        val message = messageAccessService.getAccessibleMessage(messageId, viewerId)
        val replyNodes = messageRepository.findReplyNodes(listOf(message.rootMessageId ?: messageId))
        val orderedReplies = MessageReplyTree(replyNodes).flattenBelow(messageId)
        val remainingReplyIds = findRepliesAfter(cursor, orderedReplies).filterNot { it.isDeleted }.map { it.id }

        val pageReplyIds = remainingReplyIds.take(size)
        val pageReplyById = messageRepository.findByIds(pageReplyIds).associateBy { it.id }
        val pageReplies = pageReplyIds.map { pageReplyById.getValue(it) }
        val hasNext = remainingReplyIds.size > size
        return CursorPageResponse(
            content = messageResponseAssembler.assemble(pageReplies, viewerId),
            nextCursor = if (hasNext) pageReplyIds.last().toString() else null,
            hasNext = hasNext,
            size = pageReplyIds.size,
        )
    }

    // 커서의 답글은 지운 것까지 포함한 순서에서 찾는다. 읽는 사이에 지워져도 그다음 답글부터 이어 주려는 것이다.
    private fun findRepliesAfter(
        cursor: String?,
        orderedReplies: List<OrderedMessageReply>,
    ): List<OrderedMessageReply> {
        if (cursor == null) {
            return orderedReplies
        }
        val cursorIndex = orderedReplies.indexOfFirst { it.id.toString() == cursor }
        return if (cursorIndex < 0) emptyList() else orderedReplies.drop(cursorIndex + 1)
    }
}
