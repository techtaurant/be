package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.RealtimeProperties
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.MockMakers
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.withSettings
import org.springframework.scheduling.TaskScheduler
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@DisplayName("실시간 전송 제한 시간")
class RealtimeSendTimeoutTest {
    // 만료가 이미 시작돼 취소하지 못하는 스케줄러다. 만료를 언제 돌릴지는 테스트가 정한다.
    private val expiration = slot<Runnable>()
    private val taskScheduler =
        mockk<TaskScheduler> {
            every { schedule(capture(expiration), any<Instant>()) } returns mockk { every { cancel(any()) } returns false }
        }
    private val realtimeSendTimeout = RealtimeSendTimeout(RealtimeProperties(), taskScheduler)

    @Test
    @DisplayName("전송이 끝난 뒤에야 만료가 돌면 소켓을 끊지 않아 다음 응답을 그대로 쓸 수 있다")
    fun sendWithinTimeout_expirationRunsAfterSend_keepsSocketWritable() {
        ServerSocketChannel.open().bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0)).use { server ->
            SocketChannel.open(server.localAddress).use { socketChannel ->
                // Given
                realtimeSendTimeout.sendWithinTimeout(socketChannel) {}

                // When
                expiration.captured.run()

                // Then
                assertThatCode { socketChannel.write(ByteBuffer.wrap(byteArrayOf(1))) }.doesNotThrowAnyException()
            }
        }
    }

    @Test
    @DisplayName("만료가 소켓을 끊는 도중에 전송이 끝나면 다 끊은 뒤에 돌아와, 그 뒤에 다시 쓰인 소켓을 끊지 않는다")
    fun sendWithinTimeout_sendFinishesDuringExpiration_returnsAfterShutdown() {
        // Given
        val finishedSteps = CopyOnWriteArrayList<String>()
        val shutdownStarted = CountDownLatch(1)
        val shutdownReleased = CountDownLatch(1)
        val sendFinished = CountDownLatch(1)
        // 기본 방식의 목은 JDK의 SocketChannel 자체를 바꿔 같은 JVM의 다른 테스트에 영향을 준다.
        val socketChannel = mock(SocketChannel::class.java, withSettings().mockMaker(MockMakers.SUBCLASS))
        doAnswer {
            shutdownStarted.countDown()
            shutdownReleased.await()
            finishedSteps += "소켓 끊기"
            socketChannel
        }.`when`(socketChannel).shutdownOutput()

        // When
        val sender =
            thread(isDaemon = true) {
                realtimeSendTimeout.sendWithinTimeout(socketChannel) {
                    thread(isDaemon = true) { expiration.captured.run() }
                    shutdownStarted.await()
                    sendFinished.countDown()
                }
                finishedSteps += "전송"
            }
        assertThat(sendFinished.await(10, TimeUnit.SECONDS)).describedAs("전송하는 동안 만료가 소켓을 끊기 시작한다").isTrue()
        // 전송 스레드가 끊기를 기다리며 멈추거나, 기다리지 않고 끝난 뒤에 끊기를 마저 진행한다.
        await().until { sender.state != Thread.State.RUNNABLE }
        shutdownReleased.countDown()

        // Then
        await().untilAsserted { assertThat(finishedSteps).containsExactly("소켓 끊기", "전송") }
    }
}
