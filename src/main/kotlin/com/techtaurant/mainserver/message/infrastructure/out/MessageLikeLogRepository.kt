package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.entity.MessageLikeLog
import java.util.UUID

interface MessageLikeLogRepository {
    /** 그 사람이 그 메시지에 이미 누른 기록이 있으면 추천인지 비추천인지만 바꾼다. */
    fun save(log: MessageLikeLog)

    fun deleteByMessageIdAndUserId(
        messageId: UUID,
        userId: UUID,
    )

    fun deleteAllByUserIdAndRevertLikeCount(userId: UUID)

    fun findByMessageIdInAndUserId(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): List<MessageLikeLog>
}
