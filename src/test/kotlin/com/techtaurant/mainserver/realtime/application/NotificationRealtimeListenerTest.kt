package com.techtaurant.mainserver.realtime.application

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.techtaurant.mainserver.config.RealtimeConfig
import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.notification.application.NotificationUnreadCountChangedEvent
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@DisplayName("알림 실시간 리스너")
class NotificationRealtimeListenerTest {
    private val registry = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { it.run() }
    private val notificationRecipientRepository = mockk<NotificationRecipientRepository>()
    private val countedUserIds = CopyOnWriteArrayList<Set<UUID>>()
    private val serverLogger = LoggerFactory.getLogger("com.techtaurant.mainserver") as Logger

    @Test
    @DisplayName("접속한 사람이 없으면 안 읽은 수를 조회하지 않고, 있으면 접속한 사람만 모아 한 번 조회한다")
    fun sendUnreadCounts_offlineRecipients_countsOnlyConnectedUsersOnce() {
        // Given
        stubUnreadCounts()
        val listener = createListener { it.run() }
        val offlineUserId = UUID.randomUUID()
        val connectedUserIds = setOf(openConnectedUser(), openConnectedUser())

        // When
        listener.sendUnreadCounts(NotificationUnreadCountChangedEvent(setOf(offlineUserId)))
        listener.sendUnreadCounts(NotificationUnreadCountChangedEvent(connectedUserIds + offlineUserId))

        // Then
        assertThat(countedUserIds).containsExactly(connectedUserIds)
    }

    @Test
    @DisplayName("커밋 뒤 작업의 대기열 1000개가 가득 찬 뒤 하나를 더 넘기면 예외 없이 버리고 WARN 로그를 남긴다")
    fun sendUnreadCounts_afterCommitQueueFull_dropsWithWarnLog() {
        val taskExecutor = RealtimeConfig().realtimeAfterCommitTaskExecutor().apply { afterPropertiesSet() }
        val countStarted = CountDownLatch(1)
        val countReleased = CountDownLatch(1)
        val serverLogs = recordServerLogs()
        try {
            // Given
            stubUnreadCounts {
                countStarted.countDown()
                countReleased.await()
            }
            val listener = createListener(taskExecutor)
            val event = NotificationUnreadCountChangedEvent(setOf(openConnectedUser()))
            listener.sendUnreadCounts(event)
            assertThat(countStarted.await(5, TimeUnit.SECONDS)).describedAs("커밋 뒤 작업이 전용 실행기에서 시작된다").isTrue()
            repeat(1000) { listener.sendUnreadCounts(event) }
            assertThat(serverLogs.list).noneMatch { it.level == Level.WARN }

            // When
            assertTimeoutPreemptively(Duration.ofSeconds(5)) { listener.sendUnreadCounts(event) }

            // Then
            assertThat(serverLogs.list.filter { it.level == Level.WARN }).hasSize(1)
            countReleased.countDown()
            await().until { taskExecutor.threadPoolExecutor.completedTaskCount == 1001L }
            assertThat(countedUserIds).hasSize(1001)
        } finally {
            countReleased.countDown()
            taskExecutor.shutdown()
            serverLogger.detachAppender(serverLogs)
        }
    }

    private fun recordServerLogs(): ListAppender<ILoggingEvent> =
        ListAppender<ILoggingEvent>().apply {
            start()
            serverLogger.addAppender(this)
        }

    private fun createListener(afterCommitExecutor: Executor) =
        NotificationRealtimeListener(registry, notificationRecipientRepository, RealtimeEventBroadcaster(registry), afterCommitExecutor)

    private fun openConnectedUser(): UUID = UUID.randomUUID().also { registry.openConnection(it, UUID.randomUUID()) }

    private fun stubUnreadCounts(beforeCount: () -> Unit = {}) {
        every { notificationRecipientRepository.countUnreadByUserIds(any()) } answers {
            val userIds = firstArg<Collection<UUID>>().toSet()
            countedUserIds += userIds
            beforeCount()
            userIds.associateWith { 1L }
        }
    }
}
