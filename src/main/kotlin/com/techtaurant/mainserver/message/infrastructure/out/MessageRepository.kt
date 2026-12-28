package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.application.MessageReplyNode
import com.techtaurant.mainserver.message.dto.MessageRoomResponse
import com.techtaurant.mainserver.message.entity.Message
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

    fun findById(id: UUID): Message?

    fun findByIds(ids: Collection<UUID>): List<Message>

    // 메시지와, 부모를 따라 맨 위 메시지까지 올라가며 만나는 모든 조상을 함께 준다. 순서는 정하지 않는다.
    fun findWithAncestorsById(id: UUID): List<Message>

    /** 대화 하나의 답글을 지운 것까지 모두, 순서를 정하는 데 필요한 값만 읽는다. */
    fun findReplyNodes(rootMessageId: UUID): List<MessageReplyNode>

    fun findRoomsByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageRoomResponse>>
}
