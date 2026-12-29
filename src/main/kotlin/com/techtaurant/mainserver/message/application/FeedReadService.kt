package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.dto.FeedCursor
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.message.infrastructure.out.FeedRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class FeedReadService(
    private val feedRepository: FeedRepository,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val messageReplyAuthorReadService: MessageReplyAuthorReadService,
) {
    // 볼 수 있는지 확인한 글과 요약에 담는 글이 같은 시점의 것이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getFeedMessages(
        viewerId: UUID?,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<FeedMessageResponse> {
        val feedCursor = cursor?.let { FeedCursor.decode(it) }
        if (cursor != null && feedCursor == null) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val messageCursors = feedRepository.findLatestMessageCursors(viewerId, feedCursor, limit = size + 1)
        val hasNext = messageCursors.size > size
        val pageCursors = messageCursors.take(size)
        return CursorPageResponse(
            content = getMessageResponses(pageCursors.map { it.id }, viewerId),
            nextCursor = if (hasNext) pageCursors.last().encode() else null,
            hasNext = hasNext,
            size = pageCursors.size,
        )
    }

    private fun getMessageResponses(
        messageIds: List<UUID>,
        viewerId: UUID?,
    ): List<FeedMessageResponse> {
        val messageById = messageRepository.findByIds(messageIds).associateBy { it.id }
        val messages = messageResponseAssembler.assemble(messageIds.map { messageById.getValue(it) }, viewerId)
        val replyAuthorsByMessageId = messageReplyAuthorReadService.getReplyAuthors(messageIds, viewerId)
        return messages.map { FeedMessageResponse(message = it, replyAuthors = replyAuthorsByMessageId[it.id].orEmpty()) }
    }
}
