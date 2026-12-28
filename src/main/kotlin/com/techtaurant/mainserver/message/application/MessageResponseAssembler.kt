package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class MessageResponseAssembler(
    private val messageRepository: MessageRepository,
    private val userSummaryReadService: UserSummaryReadService,
) {
    fun assemble(
        messages: List<Message>,
        viewerId: UUID?,
    ): List<MessageResponse> {
        if (messages.isEmpty()) {
            return emptyList()
        }

        val authorById = userSummaryReadService.getUserSummaries(messages.map { it.authorId })
        val roomsByMessageId = messageRepository.findRoomsByMessageIds(messages.map { it.topMessageId() }.distinct())

        return messages.map { message ->
            MessageResponse(
                id = message.id!!,
                kind = message.kind,
                author = authorById.getValue(message.authorId),
                rooms = roomsByMessageId[message.topMessageId()].orEmpty(),
                content = message.content,
                continuedContents = message.continuedContents,
                likeCount = message.likeCount,
                replyCount = message.replyCount,
                repostCount = message.repostCount,
                parentMessageId = message.parentMessageId,
                rootMessageId = message.rootMessageId,
                createdAt = message.createdAt,
            )
        }
    }

    private fun Message.topMessageId(): UUID = rootMessageId ?: id!!
}
