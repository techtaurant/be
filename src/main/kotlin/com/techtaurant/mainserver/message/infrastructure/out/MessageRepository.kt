package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.application.MessageLocation
import com.techtaurant.mainserver.message.application.MessageReplyNode
import com.techtaurant.mainserver.message.dto.MessageRoomResponse
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.dto.UserReplyPosition
import com.techtaurant.mainserver.message.entity.Message
import java.time.Instant
import java.util.UUID

interface MessageRepository {
    fun saveRootMessage(
        message: Message,
        tagIds: List<UUID>,
    ): Message

    fun saveReply(message: Message): Message

    /** 맨 위 메시지를 잠그며 답글 수를 올린다. 지웠으면 바꾸지 않고 null을 돌려준다. */
    fun incrementRootReplyCount(rootMessageId: UUID): Message?

    /** 부모부터 맨 위 메시지 바로 아래까지 답글 수를 올린다. */
    fun incrementAncestorReplyCounts(
        parentMessageId: UUID,
        rootMessageId: UUID,
    )

    fun addLikeCount(
        id: UUID,
        difference: Long,
    )

    fun addRepostCount(
        id: UUID,
        difference: Long,
    )

    fun incrementViewCount(id: UUID)

    fun incrementRepresentativeViewCount(postId: UUID)

    fun findById(id: UUID): Message?

    fun findByIdForUpdate(id: UUID): Message?

    fun lockWrittenLikedOrRepostedMessages(userId: UUID)

    fun deleteAllByAuthorId(authorId: UUID)

    fun findByIds(ids: Collection<UUID>): List<Message>

    fun countConversationsByLinkIds(linkIds: Collection<UUID>): Map<UUID, Long>

    /** 한 사람이 올린 메시지, 줄 댓글, 링크 공유 가운데 볼 수 있는 것을 최신순으로 [cursor]보다 오래된 것부터 고른다. */
    fun findUserMessageIds(
        userId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition>

    fun findUserReplyIds(
        userId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<UserReplyPosition>

    /** 답글마다 윗줄의 답글을 위에서 아래 순서로, 가까운 것부터 20개까지 준다. 맨 위 메시지는 담지 않는다. */
    fun findAncestorReplyIds(replyIds: List<UUID>): Map<UUID, List<UUID>>

    // 메시지와, 부모를 따라 맨 위 메시지까지 올라가며 만나는 모든 조상을 함께 준다. 순서는 정하지 않는다.
    fun findWithAncestorsById(id: UUID): List<Message>

    /** 새 메시지를 알릴 화면을 정하는 값을 조회 한 번으로 찾는다. 없는 메시지면 null이다. */
    fun findLocationById(id: UUID): MessageLocation?

    /** 맨 위 메시지 아래의 답글을 지운 것까지 모두, 순서를 정하는 데 필요한 값만 읽는다. */
    fun findReplyNodes(rootMessageIds: Collection<UUID>): List<MessageReplyNode>

    /** 맨 위 메시지마다 답글을 단 사람을 처음 단 순서로 [limit]명까지 준다. 지운 답글과 [viewerId]가 차단한 사람은 뺀다. */
    fun findFirstReplyAuthorIds(
        rootMessageIds: Collection<UUID>,
        viewerId: UUID?,
        limit: Int,
    ): Map<UUID, List<UUID>>

    /** 맨 위 메시지가 그 방에 올라온 시각. 올라온 적이 없으면 null이다. */
    fun findPostedAt(
        messageId: UUID,
        roomId: UUID,
    ): Instant?

    fun findRoomsByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageRoomResponse>>
}
