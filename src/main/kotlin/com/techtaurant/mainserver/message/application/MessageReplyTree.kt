package com.techtaurant.mainserver.message.application

import java.time.Instant
import java.util.UUID

data class MessageReplyNode(
    val id: UUID,
    val parentMessageId: UUID,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
)

/** 지운 답글과 그 아래의 답글은 순서만 지키고 화면에는 나오지 않도록 [isDeleted]가 true다. */
data class OrderedMessageReply(
    val id: UUID,
    val parentMessageId: UUID,
    val isDeleted: Boolean,
)

class MessageReplyTree(replyNodes: List<MessageReplyNode>) {
    private val newestFirstRepliesByParentId =
        replyNodes
            .sortedWith(compareByDescending<MessageReplyNode> { it.createdAt }.thenByDescending { it.id })
            .groupBy { it.parentMessageId }

    /** [messageId] 아래의 답글을 대화 순서로 편다. */
    fun flattenBelow(messageId: UUID): List<OrderedMessageReply> {
        val orderedReplies = mutableListOf<OrderedMessageReply>()
        // 답글은 깊이 제한이 없어 재귀로 내려가면 스택이 넘칠 수 있다. 맨 뒤에서 꺼내므로 새 답글을 먼저 쌓는다.
        val repliesToVisit = ArrayDeque(findChildren(messageId, isParentDeleted = false))
        while (repliesToVisit.isNotEmpty()) {
            val reply = repliesToVisit.removeLast()
            orderedReplies += reply
            repliesToVisit += findChildren(reply.id, isParentDeleted = reply.isDeleted)
        }
        return orderedReplies
    }

    private fun findChildren(
        parentMessageId: UUID,
        isParentDeleted: Boolean,
    ): List<OrderedMessageReply> =
        newestFirstRepliesByParentId[parentMessageId].orEmpty()
            .map { OrderedMessageReply(it.id, parentMessageId, isDeleted = isParentDeleted || it.deletedAt != null) }
}
