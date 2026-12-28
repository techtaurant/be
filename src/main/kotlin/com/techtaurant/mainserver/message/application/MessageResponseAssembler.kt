package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.infrastructure.out.MessageLikeLogRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class MessageResponseAssembler(
    private val messageRepository: MessageRepository,
    private val messageLikeLogRepository: MessageLikeLogRepository,
    private val userSummaryReadService: UserSummaryReadService,
) {
    fun assemble(
        messages: List<Message>,
        viewerId: UUID?,
    ): List<MessageResponse> {
        if (messages.isEmpty()) {
            return emptyList()
        }

        val parentAuthorIdByReplyId = findParentAuthorIds(messages)
        val userById = userSummaryReadService.getUserSummaries(messages.map { it.authorId } + parentAuthorIdByReplyId.values)
        val roomsByMessageId = messageRepository.findRoomsByMessageIds(messages.map { it.topMessageId() }.distinct())
        val likeStatusByMessageId = findLikeStatuses(messages, viewerId)

        return messages.map { message ->
            MessageResponse(
                id = message.id!!,
                kind = message.kind,
                author = userById.getValue(message.authorId),
                rooms = roomsByMessageId[message.topMessageId()].orEmpty(),
                content = message.content,
                continuedContents = message.continuedContents,
                likeCount = message.likeCount,
                likeStatus = likeStatusByMessageId[message.id] ?: LikeStatus.NONE,
                replyCount = message.replyCount,
                repostCount = message.repostCount,
                parentMessageId = message.parentMessageId,
                rootMessageId = message.rootMessageId,
                parentAuthor = parentAuthorIdByReplyId[message.parentMessageId]?.let { userById.getValue(it) },
                createdAt = message.createdAt,
            )
        }
    }

    // 부모가 답글일 때만 부모를 쓴 사람을 준다. 맨 위 메시지와 거기에 바로 단 답글뿐이면 조회하지 않는다.
    private fun findParentAuthorIds(messages: List<Message>): Map<UUID?, UUID> {
        val parentReplyIds = messages.filter { it.parentMessageId != it.rootMessageId }.mapNotNull { it.parentMessageId }
        return messageRepository.findByIds(parentReplyIds.distinct()).associate { it.id to it.authorId }
    }

    private fun findLikeStatuses(
        messages: List<Message>,
        viewerId: UUID?,
    ): Map<UUID, LikeStatus> {
        if (viewerId == null) {
            return emptyMap()
        }
        return messageLikeLogRepository.findByMessageIdInAndUserId(messages.map { it.id!! }, viewerId)
            .associate { it.messageId to if (it.isLiked) LikeStatus.LIKE else LikeStatus.DISLIKE }
    }

    private fun Message.topMessageId(): UUID = rootMessageId ?: id!!
}
