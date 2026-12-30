package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageMentionRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageMentionWriteService(
    private val mentionedHandleParser: MentionedHandleParser,
    private val messageMentionRepository: MessageMentionRepository,
    private val userBanRepository: UserBanRepository,
    private val userRepository: UserRepository,
) {
    @Transactional
    fun saveMentions(message: Message): List<UUID> {
        val writtenText = (listOf(message.content) + message.continuedContents).joinToString("\n")
        val mentionedHandles = mentionedHandleParser.parse(writtenText)
        return saveMentions(message, userRepository.findByHandleIn(mentionedHandles))
    }

    @Transactional
    fun saveMentions(
        message: Message,
        mentionedUsers: List<User>,
    ): List<UUID> {
        val mentionedUserIds = mentionedUsers.map { it.id!! }
        if (userBanRepository.existsBanBetween(message.authorId, mentionedUserIds)) {
            throw ApiException(MessageStatus.MESSAGE_MENTION_NOT_ALLOWED)
        }
        messageMentionRepository.insertIfAbsent(message, mentionedUsers)
        return mentionedUserIds
    }
}
