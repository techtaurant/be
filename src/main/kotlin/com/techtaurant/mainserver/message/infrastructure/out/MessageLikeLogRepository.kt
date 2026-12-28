package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.entity.MessageLikeLog
import java.util.UUID

interface MessageLikeLogRepository {
    fun findByMessageIdInAndUserId(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): List<MessageLikeLog>
}
