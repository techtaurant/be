package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.infrastructure.out.MessageMentionRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageMentionWriteService(
    private val mentionedHandleParser: MentionedHandleParser,
    private val messageMentionRepository: MessageMentionRepository,
    private val userRepository: UserRepository,
) {
    @Transactional
    fun saveMentions(message: Message): List<UUID> {
        val writtenText = (listOf(message.content) + message.continuedContents).joinToString("\n")
        val mentionedHandles = mentionedHandleParser.parse(writtenText)
        val mentionedUsers = userRepository.findByHandleIn(mentionedHandles)
        messageMentionRepository.insertIfAbsent(message, mentionedUsers)
        return mentionedUsers.map { it.id!! }
    }
}
