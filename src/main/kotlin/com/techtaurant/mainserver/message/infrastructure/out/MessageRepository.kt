package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.dto.MessageRoomResponse
import com.techtaurant.mainserver.message.entity.Message
import java.util.UUID

interface MessageRepository {
    fun saveRootMessage(
        message: Message,
        tagIds: List<UUID>,
    ): Message

    fun findById(id: UUID): Message?

    fun findByIds(ids: Collection<UUID>): List<Message>

    fun findRoomsByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageRoomResponse>>
}
