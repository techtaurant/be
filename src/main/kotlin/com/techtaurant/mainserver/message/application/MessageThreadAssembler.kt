package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class MessageThreadAssembler(
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    /**
     * 맨 위 메시지마다 답글 미리보기를 붙여 넘긴 순서대로 준다. 없는 메시지는 빠진다.
     * 볼 수 있는 메시지인지는 부르는 쪽이 정하므로 걸러내지 않는다.
     */
    fun assemble(
        rootMessageIds: List<UUID>,
        viewerId: UUID?,
        revealedReplyId: UUID? = null,
    ): List<MessageThreadResponse> {
        val replyTree = MessageReplyTree(messageRepository.findReplyNodes(rootMessageIds))
        val previewByRootId = rootMessageIds.associateWith { selectPreview(it, replyTree, revealedReplyId) }

        val previewReplyIds = previewByRootId.values.flatMap { it.replyIds }
        val messages = messageRepository.findByIds(rootMessageIds + previewReplyIds)
        val responseById = messageResponseAssembler.assemble(messages, viewerId).associateBy { it.id }

        return rootMessageIds.mapNotNull { responseById[it] }.map { message ->
            val preview = previewByRootId.getValue(message.id)
            MessageThreadResponse(
                message = message,
                // 순서를 정한 뒤 쓴 사람의 계정과 함께 지워진 답글은 내용을 찾을 수 없어 뺀다.
                replies = preview.replyIds.mapNotNull { responseById[it] },
                directReplyCount = preview.directReplyCount,
            )
        }
    }

    private fun selectPreview(
        rootMessageId: UUID,
        replyTree: MessageReplyTree,
        revealedReplyId: UUID?,
    ): ReplyPreview {
        val visibleReplies = replyTree.findVisibleBelow(rootMessageId)
        val directReplies = visibleReplies.filter { it.parentMessageId == rootMessageId }
        val defaultReplies =
            directReplies.take(PREVIEW_REPLIES).flatMap { listOf(it) + replyTree.findVisibleBelow(it.id).take(PREVIEW_REPLIES) }.toSet()

        // 다른 대화의 답글이거나 지운 답글이면 찾지 못해 -1이 되므로 기본으로 보이는 답글만 남는다.
        val revealedReplyIndex = visibleReplies.indexOfFirst { it.id == revealedReplyId }
        val previewReplies = visibleReplies.filterIndexed { index, reply -> index <= revealedReplyIndex || reply in defaultReplies }
        return ReplyPreview(previewReplies.take(MAX_REPLIES).map { it.id }, directReplies.size)
    }

    private fun MessageReplyTree.findVisibleBelow(messageId: UUID) = flattenBelow(messageId).filterNot { it.isDeleted }

    private data class ReplyPreview(val replyIds: List<UUID>, val directReplyCount: Int)

    companion object {
        private const val PREVIEW_REPLIES = 2
        private const val MAX_REPLIES = 100
    }
}
