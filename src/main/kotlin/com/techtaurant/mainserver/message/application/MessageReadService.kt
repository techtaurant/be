package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageReadService(
    private val messageAccessService: MessageAccessService,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val messageThreadAssembler: MessageThreadAssembler,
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

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun getMessageThread(
        messageId: UUID,
        viewerId: UUID?,
        revealedReplyId: UUID?,
    ): MessageThreadResponse {
        val message = messageAccessService.getAccessibleMessage(messageId, viewerId)
        if (message.kind == MessageKind.REPLY) {
            throw ApiException(MessageStatus.MESSAGE_NOT_FOUND)
        }
        return messageThreadAssembler.assemble(listOf(messageId), viewerId, revealedReplyId).single()
    }
}
