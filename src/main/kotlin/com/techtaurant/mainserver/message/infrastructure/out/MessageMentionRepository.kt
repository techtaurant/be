package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.dto.MessageMentionResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

interface MessageMentionRepository {
    fun insertIfAbsent(
        message: Message,
        mentionedUsers: List<User>,
    )

    fun findByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageMentionResponse>>
}
