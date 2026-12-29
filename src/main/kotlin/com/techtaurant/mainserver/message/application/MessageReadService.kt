package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.dto.MessageResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageReadService(
    private val messageAccessService: MessageAccessService,
    private val messageResponseAssembler: MessageResponseAssembler,
) {
    // 볼 수 있는지 확인한 글과 요약에 담는 글이 같은 시점의 것이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getMessage(
        messageId: UUID,
        viewerId: UUID?,
    ): MessageResponse {
        val message = messageAccessService.getAccessibleMessage(messageId, viewerId)
        return messageResponseAssembler.assemble(listOf(message), viewerId).single()
    }
}
