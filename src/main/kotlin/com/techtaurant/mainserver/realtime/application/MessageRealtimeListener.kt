package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.message.application.MessageCreatedEvent
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.realtime.dto.MessageCreatedPayload
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.util.UUID
import java.util.concurrent.Executor

@Component
class MessageRealtimeListener(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
    private val messageRepository: MessageRepository,
    private val realtimeEventBroadcaster: RealtimeEventBroadcaster,
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR) private val afterCommitExecutor: Executor,
) {
    private val log = LoggerFactory.getLogger(MessageRealtimeListener::class.java)

    // Spring은 이 콜백이 끝난 뒤에 DB 연결을 돌려주므로 여기서 조회하거나 보내지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun sendMessageCreated(event: MessageCreatedEvent) {
        if (!realtimeConnectionRegistry.hasViewingConnection()) return

        afterCommitExecutor.execute { broadcastMessageCreated(event.messageId) }
    }

    private fun broadcastMessageCreated(messageId: UUID) {
        try {
            val location = messageRepository.findLocationById(messageId) ?: return
            realtimeEventBroadcaster.broadcast(
                event =
                    RealtimeEvent(
                        "message-created",
                        MessageCreatedPayload(messageId, location.rootMessageId, location.kind, location.roomIds),
                    ),
                audience = RealtimeAudience(roomIds = location.roomIds.toSet(), postId = location.postId, linkIds = location.linkIds),
            )
        } catch (exception: Exception) {
            log.error("Failed to send created message", exception)
        }
    }
}
