package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageLinkConversationReadService(
    private val messageRepository: MessageRepository,
) {
    fun countConversations(linkIds: Collection<UUID>): Map<UUID, Long> {
        if (linkIds.isEmpty()) return emptyMap()
        val counts = messageRepository.countConversationsByLinkIds(linkIds)
        return linkIds.associateWith { counts[it] ?: 0L }
    }
}
