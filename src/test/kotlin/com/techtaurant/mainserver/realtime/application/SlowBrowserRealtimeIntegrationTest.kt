package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_SEND_TASK_EXECUTOR
import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.ReceivedEvent
import com.techtaurant.mainserver.realtime.ServerErrorLogRecorder
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeoutException

@DisplayName("느린 브라우저의 실시간 전송 제한 시간 통합 테스트")
@TestPropertySource(properties = ["realtime.send-timeout=3s"])
class SlowBrowserRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var realtimeEventBroadcaster: RealtimeEventBroadcaster

    @Autowired
    private lateinit var realtimeProperties: RealtimeProperties

    @Autowired
    @Qualifier(REALTIME_SEND_TASK_EXECUTOR)
    private lateinit var sendTaskExecutor: ThreadPoolTaskExecutor

    // 멈춘 쓰기는 브라우저가 끊으면 바로 풀린다. 먼저 끊지 않으면 다음 테스트까지 전송 스레드가 묶인다.
    @AfterEach
    fun disconnectBrowsers() = client.close()

    @Test
    @DisplayName("느린 브라우저 넷이 전송 스레드를 모두 붙잡아도 제한 시간이 지나면 다른 사용자가 이벤트를 받고 느린 연결만 닫힌다")
    fun broadcast_slowBrowsersOccupySendThreads_closesOnlySlowConnections() {
        // Given
        val otherStream = openConnected()
        val slowUser = testUserRepository.saveTestUser()
        val slowStreams = List(sendTaskExecutor.corePoolSize) { openConnectedAs(slowUser) }
        broadcast("large-event", LARGE_EVENT_DATA, slowUser)
        await().until { sendTaskExecutor.activeCount == slowStreams.size }

        // When
        broadcast("small-event", "{}", user)

        // Then
        assertThatCode { assertThat(nextEvent(otherStream).name).isEqualTo("small-event") }
            .`as`("전송 제한 시간이 지난 뒤 다른 사용자가 받은 이벤트")
            .doesNotThrowAnyException()
        await().untilAsserted { assertThat(connectionRegistry.countOpenConnections()).isEqualTo(1) }
        awaitAsyncRequests(1)
        // 오류로 끊기든 정상으로 끝나든 브라우저는 다시 연결하므로, 끝나지 않는 것만 실패다.
        slowStreams.forEach { stream ->
            assertThat(runCatching { stream.readUntilEnd() }.exceptionOrNull() is TimeoutException).isFalse()
        }
        broadcast("small-event", "{}", user)
        assertThat(nextEvent(otherStream).name).isEqualTo("small-event")
    }

    @Test
    @DisplayName("이벤트를 조금씩 계속 읽는 느린 브라우저도 보내기 시작한 뒤 제한 시간이 지나면 연결이 닫힌다")
    fun broadcast_slowBrowserKeepsReading_closesConnectionAfterSendTimeout() {
        // Given
        val stream = openConnected()

        // When
        broadcast("large-event", LARGE_EVENT_DATA.repeat(2), user)

        // Then
        await().pollInterval(Duration.ofMillis(100)).untilAsserted {
            stream.skip(100_000)
            assertThat(connectionRegistry.countOpenConnections()).isZero()
        }
        awaitAsyncRequests(0)
    }

    @Test
    @DisplayName("제한 시간이 지나 느린 브라우저의 연결을 닫아도 ERROR 로그가 남지 않는다")
    fun broadcast_slowBrowserExceedsSendTimeout_closesWithoutErrorLog() {
        ServerErrorLogRecorder().use { errorLogs ->
            // Given
            openConnected()

            // When
            broadcast("large-event", LARGE_EVENT_DATA, user)

            // Then
            await().untilAsserted { assertThat(connectionRegistry.countOpenConnections()).isZero() }
            awaitAsyncRequests(0)
            assertThat(errorLogs.messages).isEmpty()
        }
    }

    @Test
    @DisplayName("잠시 멈췄다가 제한 시간 안에 다시 읽은 브라우저는 이벤트를 모두 받고 끊기지 않는다")
    fun broadcast_browserResumesWithinSendTimeout_keepsConnection() {
        // Given
        val stream = openConnected()
        broadcast("large-event", LARGE_EVENT_DATA, user)
        await().until { sendTaskExecutor.activeCount == 1 }
        Thread.sleep(realtimeProperties.sendTimeout.dividedBy(6).toMillis())

        // When
        val receivedEvent = nextEvent(stream)

        // Then
        assertThat(receivedEvent.name).isEqualTo("large-event")
        assertThat(receivedEvent.data?.length).isEqualTo(LARGE_EVENT_DATA.length)
        broadcast("small-event", "{}", user)
        assertThat(nextEvent(stream).name).isEqualTo("small-event")
        assertThat(connectionRegistry.countOpenConnections()).isEqualTo(1)
    }

    @Test
    @DisplayName("이벤트 사이가 제한 시간보다 길어도 연결이 끊기지 않고 다음 이벤트를 받는다")
    fun broadcast_idleLongerThanSendTimeout_keepsConnection() {
        // Given
        val stream = openConnected()
        val idleTime = realtimeProperties.sendTimeout.plusMillis(500)

        repeat(2) {
            // When
            broadcast("small-event", "{}", user)

            // Then
            assertThat(nextEvent(stream).name).isEqualTo("small-event")
            await().during(idleTime).atMost(idleTime.multipliedBy(3)).until { connectionRegistry.countOpenConnections() == 1 }
        }
        broadcast("small-event", "{}", user)
        assertThat(nextEvent(stream).name).isEqualTo("small-event")
    }

    @Test
    @DisplayName("스트림에 쓴 소켓은 다음 요청이 다시 쓰지 않아, 이어 보낸 요청은 응답 없이 연결만 끝난다")
    fun openEventStream_nextRequestOnSameSocket_closesSocketWithoutServingIt() {
        Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
            // Given
            socket.soTimeout = 10_000
            val streamRequest = getRequest("/api/events/stream?connectionId=${UUID.randomUUID()}")
            // 다시 쓰는 서버라면 이 요청에 답한 뒤 소켓을 닫아 본문의 끝을 알 수 있다.
            val nextRequest = getRequest("/api/notifications/unread-count", "Connection: close")
            socket.getOutputStream().write((streamRequest + nextRequest).toByteArray())
            val lines = generateSequence(socket.getInputStream().bufferedReader()::readLine).iterator()
            val linesUntilConnected = lines.asSequence().takeWhile { it != "event:connected" }.toList()

            // When
            connectionRegistry.closeAllConnections()

            // Then
            val linesUntilClosed = readUntilSocketCloses(lines)
            assertThat((linesUntilConnected + linesUntilClosed).filter { it.startsWith("HTTP/1.1") }).hasSize(1)
        }
    }

    private fun getRequest(
        path: String,
        vararg headers: String,
    ): String =
        listOf("GET $path HTTP/1.1", "Host: localhost", "Cookie: ${JwtConstants.ACCESS_TOKEN_COOKIE}=$accessToken", *headers)
            .joinToString(separator = "\r\n", postfix = "\r\n\r\n")

    // 읽지 않은 요청이 남은 소켓을 서버가 닫으면 운영체제가 끝 대신 연결 재설정을 알릴 수 있다.
    private fun readUntilSocketCloses(lines: Iterator<String>): List<String> {
        val receivedLines = mutableListOf<String>()
        try {
            lines.forEach { receivedLines += it }
        } catch (_: SocketException) {
            return receivedLines
        }
        return receivedLines
    }

    private fun broadcast(
        name: String,
        data: String,
        recipient: User,
    ) = realtimeEventBroadcaster.broadcast(RealtimeEvent(name, data), RealtimeAudience(setOf(recipient.id!!)))

    // 20초마다 도는 심장 박동이 사이에 끼어들 수 있다.
    private fun nextEvent(stream: TestEventStream): ReceivedEvent = generateSequence { stream.nextEvent() }.first { it.name != "heartbeat" }

    private fun openConnectedAs(owner: User): TestEventStream =
        client.open(jwtTokenProvider.accessTokenOf(owner)).also { assertThat(it.nextEvent().name).isEqualTo("connected") }

    private companion object {
        // 운영체제의 송신 버퍼(리눅스 기본 최대 4MB)와 클라이언트의 수신 버퍼를 합친 것보다 커야 쓰기가 멈춘다.
        val LARGE_EVENT_DATA = "x".repeat(16_000_000)
    }
}
