package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.message.application.MessageCreatedEvent
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.realtime.dto.RoomUnreadCountPayload
import com.techtaurant.mainserver.room.application.RoomReadEvent
import com.techtaurant.mainserver.room.infrastructure.out.RoomUnreadCount
import com.techtaurant.mainserver.room.infrastructure.out.RoomUnreadCountRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.util.UUID
import java.util.concurrent.Executor

@Component
class RoomRealtimeListener(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
    private val messageRepository: MessageRepository,
    private val roomUnreadCountRepository: RoomUnreadCountRepository,
    private val realtimeEventBroadcaster: RealtimeEventBroadcaster,
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR) private val afterCommitExecutor: Executor,
) {
    private val log = LoggerFactory.getLogger(RoomRealtimeListener::class.java)

    // Spring은 이 콜백이 끝난 뒤에 DB 연결을 돌려주므로 여기서 조회하거나 보내지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun sendUnreadCounts(event: MessageCreatedEvent) {
        if (realtimeConnectionRegistry.countOpenConnections() == 0) return

        executeAfterCommit { broadcastToOtherParticipants(event.messageId) }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun sendUnreadCounts(event: RoomReadEvent) {
        val connectedUserIds = realtimeConnectionRegistry.findConnectedUserIds(setOf(event.userId))
        if (connectedUserIds.isEmpty()) return

        executeAfterCommit {
            broadcastUnreadCounts(listOf(event.roomId), connectedUserIds) { RealtimeAudience(userIds = setOf(it.userId)) }
        }
    }

    private fun broadcastToOtherParticipants(messageId: UUID) {
        val location = messageRepository.findLocationById(messageId) ?: return
        if (location.kind == MessageKind.REPLY || location.roomIds.isEmpty()) return
        val connectedUserIds = realtimeConnectionRegistry.findConnectedUserIds() - location.authorId
        if (connectedUserIds.isEmpty()) return

        broadcastUnreadCounts(location.roomIds, connectedUserIds) {
            RealtimeAudience(userIds = setOf(it.userId), excludedRoomId = it.roomId)
        }
    }

    private fun broadcastUnreadCounts(
        roomIds: List<UUID>,
        userIds: Set<UUID>,
        audienceOf: (RoomUnreadCount) -> RealtimeAudience,
    ) = roomUnreadCountRepository.countUnreadMessages(roomIds, userIds).forEach {
        val event = RealtimeEvent("room-unread-count-changed", RoomUnreadCountPayload(it.roomId, it.unreadCount))
        realtimeEventBroadcaster.broadcast(event, audienceOf(it))
    }

    private fun executeAfterCommit(task: () -> Unit) =
        afterCommitExecutor.execute {
            try {
                task()
            } catch (exception: Exception) {
                log.error("Failed to send unread room message counts", exception)
            }
        }
}
