package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.entity.RoomMember
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class RoomMembershipService(
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {
    @Transactional
    fun joinRoom(
        userId: UUID,
        roomId: UUID,
    ) {
        validateRoomExists(roomId)
        validateUserExists(userId)

        val joinedAt = Instant.now()
        roomMemberRepository.join(RoomMember(tagId = roomId, userId = userId, joinedAt = joinedAt, lastReadAt = joinedAt))
    }

    @Transactional
    fun leaveRoom(
        userId: UUID,
        roomId: UUID,
    ) {
        validateRoomExists(roomId)

        roomMemberRepository.leave(roomId, userId)
    }

    @Transactional
    fun muteRoom(
        userId: UUID,
        roomId: UUID,
    ) {
        validateRoomExists(roomId)
        validateUserExists(userId)

        roomMemberRepository.mute(RoomMember(tagId = roomId, userId = userId, joinedAt = null, lastReadAt = Instant.now()))
    }

    @Transactional
    fun unmuteRoom(
        userId: UUID,
        roomId: UUID,
    ) {
        validateRoomExists(roomId)

        roomMemberRepository.unmute(roomId, userId)
    }

    @Transactional
    fun markRoomRead(
        userId: UUID,
        roomId: UUID,
        lastReadMessageId: UUID,
    ) {
        validateRoomExists(roomId)
        val lastReadAt =
            messageRepository.findPostedAt(lastReadMessageId, roomId) ?: throw ApiException(MessageStatus.MESSAGE_NOT_FOUND)

        val isAdvanced = roomMemberRepository.advanceLastReadAt(roomId, userId, lastReadAt)
        if (isAdvanced) {
            eventPublisher.publishEvent(RoomReadEvent(userId, roomId))
        }
    }

    @Transactional
    fun joinRoomsWithoutMembers(
        userId: UUID,
        tagIds: Collection<UUID>,
    ) {
        val tagIdsWithoutMembers = tagIds - roomMemberRepository.findTagIdsWithMembers(tagIds)
        val joinedAt = Instant.now()
        // 한 사람의 두 요청이 서로의 행을 기다리다 멈추지 않도록 같은 순서로 넣는다.
        val openers =
            tagIdsWithoutMembers.sorted().map { tagId ->
                RoomMember(tagId = tagId, userId = userId, joinedAt = joinedAt, lastReadAt = joinedAt)
            }
        roomMemberRepository.insertIfAbsent(openers)
    }

    private fun validateRoomExists(roomId: UUID) {
        roomRepository.findById(roomId) ?: throw ApiException(RoomStatus.ROOM_NOT_FOUND)
    }

    // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 행을 만들기 전에 사용자가 있는지 확인한다.
    private fun validateUserExists(userId: UUID) {
        if (!userRepository.existsById(userId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
    }
}
