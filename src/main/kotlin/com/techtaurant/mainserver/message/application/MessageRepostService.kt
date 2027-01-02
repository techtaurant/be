package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepostRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageRepostService(
    private val messageAccessService: MessageAccessService,
    private val messageRepository: MessageRepository,
    private val messageRepostRepository: MessageRepostRepository,
    private val userRepository: UserRepository,
) {
    /** 새로 리포스트했으면 true, 이미 했으면 false를 돌려준다. */
    @Transactional
    fun repost(
        messageId: UUID,
        userId: UUID,
    ): Boolean {
        val message = getAccessibleMessage(messageId, userId)
        if (message.parentMessageId != null) {
            throw ApiException(MessageStatus.MESSAGE_REPLY_NOT_REPOSTABLE)
        }
        lockAccessibleMessage(messageId, userId)

        val isInserted = messageRepostRepository.insertIfAbsent(messageId, userId)
        if (isInserted) {
            messageRepository.addRepostCount(messageId, 1L)
        }
        return isInserted
    }

    /** 리포스트가 있어서 지웠으면 true, 없었으면 false를 돌려준다. */
    @Transactional
    fun cancelRepost(
        messageId: UUID,
        userId: UUID,
    ): Boolean {
        getAccessibleMessage(messageId, userId)
        lockAccessibleMessage(messageId, userId)

        val isDeleted = messageRepostRepository.deleteByMessageIdAndUserId(messageId, userId)
        if (isDeleted) {
            messageRepository.addRepostCount(messageId, -1L)
        }
        return isDeleted
    }

    @Transactional
    fun deleteRepostsByUserId(userId: UUID) {
        messageRepository.lockWrittenLikedOrRepostedMessages(userId)
        messageRepostRepository.deleteAllByUserIdAndRevertRepostCount(userId)
    }

    // 탈퇴한 사용자의 토큰도 인증 필터를 통과한다. 계정 삭제가 사용자, 메시지 순서로 잠그므로 여기서도 사용자를 먼저 잠근다.
    private fun getAccessibleMessage(
        messageId: UUID,
        userId: UUID,
    ): Message {
        if (!userRepository.existsByIdForKeyShare(userId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
        return messageAccessService.getAccessibleMessage(messageId, userId)
    }

    // 기다리는 사이에 메시지가 지워졌을 수 있어 잠근 뒤에 다시 확인한다.
    private fun lockAccessibleMessage(
        messageId: UUID,
        userId: UUID,
    ) {
        messageRepository.findByIdForUpdate(messageId)
        messageAccessService.getAccessibleMessage(messageId, userId)
    }
}
