package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.user.application.UserBanService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageAccessService(
    private val messageRepository: MessageRepository,
    private val userBanService: UserBanService,
) {
    /** 차단은 답글도 맨 위 메시지로 판단한다. 목록에서 대화째 숨긴 메시지가 답글의 주소로 열리지 않게 하려는 것이다. */
    fun getAccessibleMessage(
        messageId: UUID,
        viewerId: UUID?,
    ): Message {
        val messageWithAncestors = messageRepository.findWithAncestorsById(messageId)
        val message = messageWithAncestors.find { it.id == messageId } ?: throw ApiException(MessageStatus.MESSAGE_NOT_FOUND)
        val rootMessage = messageWithAncestors.single { it.parentMessageId == null }

        // 지웠다고 먼저 알리면 볼 수 없는 메시지가 있었다는 것이 드러나므로 차단을 먼저 확인한다.
        if (rootMessage.authorId in userBanService.getBannedUserIds(viewerId)) {
            throw ApiException(MessageStatus.MESSAGE_NOT_FOUND)
        }
        if (messageWithAncestors.any { it.deletedAt != null }) {
            throw ApiException(MessageStatus.MESSAGE_ALREADY_DELETED)
        }
        return message
    }
}
