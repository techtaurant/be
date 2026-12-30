package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.room.entity.RoomReplyNotice
import com.techtaurant.mainserver.room.infrastructure.out.RoomReplyNoticeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class RoomReplyNoticeService(
    private val messageRepository: MessageRepository,
    private val roomReplyNoticeRepository: RoomReplyNoticeRepository,
) {
    /** 답글을 단 방이 맨 위 메시지의 방이 아니면 아무 방에도 알리지 않는다. */
    @Transactional
    fun notifyOtherRooms(
        replyMessageId: UUID,
        rootMessageId: UUID,
        repliedRoomId: UUID,
        repliedAt: Instant,
    ) {
        val rooms = messageRepository.findRoomsByMessageIds(listOf(rootMessageId))[rootMessageId].orEmpty()
        val roomIds = rooms.map { it.id }
        if (repliedRoomId !in roomIds) {
            return
        }
        val notices =
            roomIds.filter { it != repliedRoomId }
                .map { RoomReplyNotice(tagId = it, replyMessageId = replyMessageId, createdAt = repliedAt) }
        roomReplyNoticeRepository.saveAll(notices)
    }
}
