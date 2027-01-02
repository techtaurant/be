package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.entity.MessageLikeLog
import com.techtaurant.mainserver.message.infrastructure.out.MessageLikeLogRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageLikeLogService(
    private val messageAccessService: MessageAccessService,
    private val messageRepository: MessageRepository,
    private val messageLikeLogRepository: MessageLikeLogRepository,
    private val userRepository: UserRepository,
) {
    /** 누른 뒤의 상태를 기록하고, 상태가 실제로 바뀌었는지를 돌려준다. */
    @Transactional
    fun recordLike(
        messageId: UUID,
        userId: UUID,
        likeStatus: LikeStatus,
    ): Boolean {
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 기록하기 전에 사용자가 있는지 확인한다.
        // 계정 삭제가 사용자, 메시지 순서로 잠그므로 여기서도 메시지보다 사용자를 먼저 잠근다.
        if (!userRepository.existsByIdForKeyShare(userId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
        messageAccessService.getAccessibleMessage(messageId, userId)

        // 처음 누를 때는 잠글 기록이 없으므로 메시지를 잠근다. 기다리는 사이에 메시지나 그 위가 지워졌을 수 있어 잠근 뒤에 다시 확인한다.
        messageRepository.findByIdForUpdate(messageId)
        messageAccessService.getAccessibleMessage(messageId, userId)

        val difference = scoreOf(likeStatus) - scoreOf(findLikeStatus(messageId, userId))
        if (difference == 0L) {
            return false
        }
        if (likeStatus == LikeStatus.NONE) {
            messageLikeLogRepository.deleteByMessageIdAndUserId(messageId, userId)
        } else {
            messageLikeLogRepository.save(MessageLikeLog(messageId, userId, isLiked = likeStatus == LikeStatus.LIKE))
        }
        messageRepository.addLikeCount(messageId, difference)
        return true
    }

    @Transactional
    fun deleteLikesByUserId(userId: UUID) {
        messageRepository.lockWrittenLikedOrRepostedMessages(userId)
        messageLikeLogRepository.deleteAllByUserIdAndRevertLikeCount(userId)
    }

    private fun findLikeStatus(
        messageId: UUID,
        userId: UUID,
    ): LikeStatus {
        val likeLog = messageLikeLogRepository.findByMessageIdInAndUserId(listOf(messageId), userId).singleOrNull()
        return when (likeLog?.isLiked) {
            true -> LikeStatus.LIKE
            false -> LikeStatus.DISLIKE
            null -> LikeStatus.NONE
        }
    }

    private fun scoreOf(likeStatus: LikeStatus): Long =
        when (likeStatus) {
            LikeStatus.LIKE -> 1L
            LikeStatus.NONE -> 0L
            LikeStatus.DISLIKE -> -1L
        }
}
