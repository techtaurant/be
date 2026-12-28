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

    // 메시지와, 부모를 따라 맨 위 메시지까지 올라가며 만나는 모든 조상을 함께 준다. 순서는 정하지 않는다.
    fun findWithAncestorsById(id: UUID): List<Message>

    fun findRoomsByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageRoomResponse>>
}
