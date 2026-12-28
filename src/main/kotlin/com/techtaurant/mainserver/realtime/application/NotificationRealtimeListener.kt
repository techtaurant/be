package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.notification.application.NotificationUnreadCountChangedEvent
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.util.UUID
import java.util.concurrent.Executor

@Component
class NotificationRealtimeListener(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
    private val notificationRecipientRepository: NotificationRecipientRepository,
    private val realtimeEventBroadcaster: RealtimeEventBroadcaster,
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR) private val afterCommitExecutor: Executor,
) {
    private val log = LoggerFactory.getLogger(NotificationRealtimeListener::class.java)

    // Spring은 이 콜백이 끝난 뒤에 DB 연결을 돌려주므로 여기서 조회하거나 보내지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun sendUnreadCounts(event: NotificationUnreadCountChangedEvent) {
        val connectedUserIds = realtimeConnectionRegistry.findConnectedUserIds(event.recipientUserIds)
        if (connectedUserIds.isEmpty()) return

        afterCommitExecutor.execute { broadcastUnreadCounts(connectedUserIds) }
    }

    private fun broadcastUnreadCounts(userIds: Set<UUID>) {
        try {
            notificationRecipientRepository.countUnreadByUserIds(userIds).forEach { (userId, unreadCount) ->
                realtimeEventBroadcaster.broadcast(
                    event = RealtimeEvent("notification-unread-count-changed", NotificationUnreadCountResponse(unreadCount)),
                    audience = RealtimeAudience(setOf(userId)),
                )
            }
        } catch (exception: Exception) {
            log.error("Failed to send unread notification counts", exception)
        }
    }
}
