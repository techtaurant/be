package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.message.application.MessageCreatedEvent
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID

@DisplayName("메시지 실시간 리스너")
class MessageRealtimeListenerTest {
    @Test
    @DisplayName("방, 글, 링크를 보는 연결이 없으면 받을 화면을 조회하지 않고, 있으면 커밋 뒤 작업에서 한 번 조회한다")
    fun sendMessageCreated_noViewingConnection_findsLocationOnlyAfterScreenOpened() {
        // Given
        val registry = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { it.run() }
        val messageRepository = mockk<MessageRepository> { every { findLocationById(any()) } returns null }
        val afterCommitTasks = mutableListOf<Runnable>()
        val listener =
            MessageRealtimeListener(registry, messageRepository, RealtimeEventBroadcaster(registry)) { afterCommitTasks += it }
        val event = MessageCreatedEvent(UUID.randomUUID())
        registry.openConnection(UUID.randomUUID(), UUID.randomUUID())

        // When & Then
        listener.sendMessageCreated(event)
        afterCommitTasks.forEach { it.run() }
        verify { messageRepository wasNot Called }

        // When & Then
        registry.openConnection(UUID.randomUUID(), UUID.randomUUID(), roomId = UUID.randomUUID())
        afterCommitTasks.clear()
        listener.sendMessageCreated(event)
        verify { messageRepository wasNot Called }
        afterCommitTasks.forEach { it.run() }
        verify(exactly = 1) { messageRepository.findLocationById(event.messageId) }
    }
}
