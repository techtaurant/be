package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.application.RoomReplyNoticeService
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class MessageReplyWriteService(
    private val mentionedHandleParser: MentionedHandleParser,
    private val messageAccessService: MessageAccessService,
    private val messageContentValidator: MessageContentValidator,
    private val messageMentionWriteService: MessageMentionWriteService,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val roomReplyNoticeService: RoomReplyNoticeService,
    private val userRepository: UserRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {
    @Transactional
    fun createReply(
        authorId: UUID,
        parentMessageId: UUID,
        request: CreateMessageReplyRequest,
    ): MessageResponse {
        val content = request.content.trim()
        val mentionedHandles = mentionedHandleParser.parse(content)
        // 계정 삭제가 사용자, 메시지 순서로 잠그므로 외래 키 검사가 잠글 작성자와 언급된 사용자를 메시지보다 먼저 잠근다.
        val lockedUsers = userRepository.findByIdOrHandleInForKeyShare(authorId, mentionedHandles)
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과한다.
        if (lockedUsers.none { it.id == authorId }) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
        val mentionedUsers = lockedUsers.filter { it.handle in mentionedHandles }
        messageContentValidator.validate(content, request.linkId)
        val rootMessageId = messageAccessService.getAccessibleMessage(parentMessageId, authorId).rootMessageId ?: parentMessageId

        // 대화를 바꾸는 요청은 모두 맨 위 메시지부터 잠근다. 기다리는 사이에 지워졌을 수 있어 부모와 그 위의 답글은 잠근 뒤에 다시 확인한다.
        val rootMessage =
            messageRepository.incrementRootReplyCount(rootMessageId)
                ?: throw ApiException(MessageStatus.MESSAGE_ALREADY_DELETED)
        val parentMessage = messageAccessService.getAccessibleMessage(parentMessageId, authorId)
        messageRepository.incrementAncestorReplyCounts(parentMessageId, rootMessageId)

        val reply =
            messageRepository.saveReply(
                Message(
                    kind = MessageKind.REPLY,
                    authorId = authorId,
                    content = content,
                    parentMessageId = parentMessage.id,
                    rootMessageId = rootMessage.id,
                    linkId = request.linkId,
                ),
            )
        messageMentionWriteService.saveMentions(reply, mentionedUsers)
        request.roomId?.let { roomReplyNoticeService.notifyOtherRooms(reply.id!!, rootMessageId, it, reply.createdAt) }
        eventPublisher.publishEvent(MessageCreatedEvent(reply.id!!))
        return messageResponseAssembler.assemble(listOf(reply), viewerId = authorId).single()
    }
}
