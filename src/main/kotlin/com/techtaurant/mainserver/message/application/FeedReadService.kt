package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.dto.FeedCursor
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.FeedRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

// 볼 수 있는지 확인한 글과 요약에 담는 글이 같은 시점의 것이어야 한다.
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class FeedReadService(
    private val feedRepository: FeedRepository,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val messageReplyAuthorReadService: MessageReplyAuthorReadService,
) {
    fun getFeedMessages(
        viewerId: UUID?,
        kinds: List<MessageKind>?,
        sort: FeedSortType,
        period: FeedPeriod,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<FeedMessageResponse> = getFeedPage(viewerId, kinds, sort, period, cursor, size, followerId = null)

    fun getFollowingFeedMessages(
        viewerId: UUID,
        kinds: List<MessageKind>?,
        sort: FeedSortType,
        period: FeedPeriod,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<FeedMessageResponse> = getFeedPage(viewerId, kinds, sort, period, cursor, size, followerId = viewerId)

    private fun getFeedPage(
        viewerId: UUID?,
        kinds: List<MessageKind>?,
        sort: FeedSortType,
        period: FeedPeriod,
        cursor: String?,
        size: Int,
        followerId: UUID?,
    ): CursorPageResponse<FeedMessageResponse> {
        val feedCursor = cursor?.let { FeedCursor.decode(it) }
        if (cursor != null && feedCursor?.sortType != sort) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val messageCursors =
            feedRepository.findMessageCursors(
                viewerId,
                kinds,
                sort,
                period,
                feedCursor,
                limit = size + 1,
                followerId = followerId,
            )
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
        if (messageIds.isEmpty()) {
            return emptyList()
        }
        val messageById = messageRepository.findByIds(messageIds).associateBy { it.id }
        val messages = messageResponseAssembler.assemble(messageIds.map { messageById.getValue(it) }, viewerId)
        val replyAuthorsByMessageId = messageReplyAuthorReadService.getReplyAuthors(messageIds, viewerId)
        return messages.map { FeedMessageResponse(message = it, replyAuthors = replyAuthorsByMessageId[it.id].orEmpty()) }
    }
}
