package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.dto.MessageResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageReadService(
    private val messageAccessService: MessageAccessService,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    fun getMessage(
        messageId: UUID,
        viewerId: UUID?,
    ): MessageResponse {
        val message = messageAccessService.getAccessibleMessage(messageId, viewerId)
        return messageResponseAssembler.assemble(listOf(message), viewerId).single()
    }
}
