package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageViewService(
    private val messageAccessService: MessageAccessService,
    private val messageRepository: MessageRepository,
) {
    @Transactional
    fun recordView(
        messageId: UUID,
        viewerId: UUID?,
    ) {
        val message = messageAccessService.getAccessibleMessage(messageId, viewerId)
        messageRepository.incrementViewCount(message.rootMessageId ?: messageId)
    }
}
