package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageWriteService(
    private val messageMentionWriteService: MessageMentionWriteService,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val roomRepository: RoomRepository,
    private val userRepository: UserRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {
    @Transactional
    fun createMessage(
        authorId: UUID,
        request: CreateMessageRequest,
    ): MessageResponse {
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 작성자로 저장하기 전에 사용자가 있는지 확인한다.
        if (!userRepository.existsById(authorId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
        val contents = (listOf(request.content) + request.continuedContents).map { it.trim() }.filter { it.isNotEmpty() }
        if (contents.isEmpty()) {
            throw ApiException(MessageStatus.MESSAGE_CONTENT_REQUIRED)
        }
        val roomIds = request.roomIds.distinct()
        if (roomRepository.countByIds(roomIds) != roomIds.size) {
            throw ApiException(MessageStatus.MESSAGE_ROOM_NOT_FOUND)
        }

        val message =
            Message(
                kind = MessageKind.MESSAGE,
                authorId = authorId,
                content = contents.first(),
                continuedContents = contents.drop(1),
            )
        val savedMessage = saveRootMessage(message, roomIds)
        eventPublisher.publishEvent(MessageCreatedEvent(savedMessage.id!!))
        return messageResponseAssembler.assemble(listOf(savedMessage), viewerId = authorId).single()
    }

    /** 맨 위 메시지를 새로 쓰는 하나뿐인 길이다. 메시지의 종류와 관계없이 함께 저장할 것은 여기에 둔다. MessageCreatedEvent는 부르는 쪽이 발행한다. */
    @Transactional
    fun saveRootMessage(
        message: Message,
        tagIds: List<UUID>,
    ): Message {
        val savedMessage = messageRepository.saveRootMessage(message, tagIds)
        messageMentionWriteService.saveMentions(savedMessage)
        return savedMessage
    }
}
