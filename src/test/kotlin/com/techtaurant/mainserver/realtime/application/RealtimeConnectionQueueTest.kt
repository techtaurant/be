package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.realtime.infrastructure.`in`.EventStreamController
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.MethodParameter
import org.springframework.http.converter.StringHttpMessageConverter
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter
import org.springframework.mock.web.MockAsyncContext
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.context.request.async.StandardServletAsyncWebRequest
import org.springframework.web.context.request.async.WebAsyncUtils
import org.springframework.web.method.support.ModelAndViewContainer
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitterReturnValueHandler
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("실시간 연결별 대기열")
class RealtimeConnectionQueueTest {
    private val sendExecutor = Executors.newCachedThreadPool()
    private val registry = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter(), sendExecutor)
    private val userId = UUID.randomUUID()
    private val connectionId = UUID.randomUUID()
    private val stalledResponse = StallableResponse()

    @AfterEach
    fun releaseThreads() {
        stalledResponse.resume()
        sendExecutor.shutdownNow()
    }

    @Test
    @DisplayName("보내기가 멈춘 연결의 대기열이 가득 찬 뒤 하나를 더 보내면 그 연결만 닫히고 다른 연결은 계속 받는다")
    fun sendHeartbeats_stalledConnectionQueueFull_closesOnlyThatConnection() {
        // Given
        openStalledConnection()
        val healthyResponse = StallableResponse().also { it.receive(registry.openConnection(UUID.randomUUID(), UUID.randomUUID())) }
        repeat(4) {
            val expectedCount = healthyResponse.countHeartbeats() + 25
            repeat(25) { withoutWaiting { registry.sendHeartbeats() } }
            await().until { healthyResponse.countHeartbeats() == expectedCount }
        }
        assertThat(registry.countOpenConnections()).isEqualTo(2)

        // When
        withoutWaiting { registry.sendHeartbeats() }

        // Then
        await().until { healthyResponse.countHeartbeats() == 101 }
        assertThat(registry.countOpenConnections()).isEqualTo(1)
        stalledResponse.resume()
        await().until { stalledResponse.isEnded() }
        assertThat(healthyResponse.isEnded()).isFalse()
    }

    @Test
    @DisplayName("보내기가 멈춘 연결과 같은 connectionId로 다시 열면 기다리지 않고 새 연결이 열린다")
    fun openConnection_previousConnectionStalled_opensWithoutWaiting() {
        // Given
        openStalledConnection()

        // When
        val newConnection = withoutWaiting { registry.openConnection(userId, connectionId) }

        // Then
        val newResponse = StallableResponse().also { it.receive(newConnection) }
        await().until { "event:connected" in newResponse.contentAsString }
        assertThat(registry.countOpenConnections()).isEqualTo(1)
        stalledResponse.resume()
        await().until { stalledResponse.isEnded() }
    }

    @Test
    @DisplayName("서버를 종료할 때 전송 실행기가 먼저 내려가고 멈춘 연결이 있어도 기다리지 않고 나머지 연결을 닫는다")
    fun closeAllConnections_stalledConnection_closesOthersWithoutWaiting() {
        // Given
        openStalledConnection()
        val healthyResponse = StallableResponse().also { it.receive(registry.openConnection(UUID.randomUUID(), UUID.randomUUID())) }
        await().until { "event:connected" in healthyResponse.contentAsString }
        sendExecutor.shutdown()

        // When
        withoutWaiting { registry.closeAllConnections() }

        // Then
        await().until { healthyResponse.isEnded() }
        stalledResponse.resume()
        await().until { stalledResponse.isEnded() }
    }

    @Test
    @DisplayName("등록과 connected 사이에 심장 박동이 돌아도 첫 이벤트는 retry가 담긴 connected다")
    fun openConnection_heartbeatDuringRegistration_sendsConnectedFirst() {
        // Given
        // 전송을 맡은 스레드가 곧바로 도는 것과 같은 순서를 늘 만든다.
        val registrySendingAtOnce = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { it.run() }
        val previousResponse = StallableResponse().also { it.receive(registrySendingAtOnce.openConnection(userId, connectionId)) }
        // 같은 connectionId로 다시 열면 새 연결을 등록한 바로 뒤에 이전 연결이 닫힌다.
        previousResponse.onEnd { registrySendingAtOnce.sendHeartbeats() }

        // When
        val newResponse = StallableResponse().also { it.receive(registrySendingAtOnce.openConnection(userId, connectionId)) }

        // Then
        assertThat(newResponse.countHeartbeats()).isEqualTo(1)
        assertThat(newResponse.contentAsString).matches("(?s)retry:\\d+\nevent:connected\ndata:\\{}\n\n.*")
    }

    @Test
    @DisplayName("전송 실행기가 돌지 않아도 connected를 받아, 응답 헤더를 요청 스레드와 전송 스레드가 함께 쓰지 않는다")
    fun openConnection_sendExecutorNeverRuns_receivesConnected() {
        // Given
        val registryWithoutSending = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { }

        // When
        val response = StallableResponse().also { it.receive(registryWithoutSending.openConnection(userId, connectionId)) }

        // Then
        assertThat(response.contentAsString).matches("retry:\\d+\nevent:connected\ndata:\\{}\n\n")
    }

    private fun openStalledConnection() {
        stalledResponse.receive(registry.openConnection(userId, connectionId))
        await().until { "event:connected" in stalledResponse.contentAsString }
        stalledResponse.stallNextWrite()
        sendExecutor.execute { registry.sendHeartbeats() }
        stalledResponse.awaitStalledWrite()
    }

    // 멈춘 잠금은 인터럽트로 풀리지 않으므로 다른 스레드에서 부르고 시간이 지나면 버린다.
    private fun <T> withoutWaiting(call: () -> T): T = assertTimeoutPreemptively<T>(Duration.ofSeconds(5), call)
}

/** 서블릿 컨테이너 대신 연결의 이벤트를 받는다. 느린 브라우저처럼 쓰기를 멈춰 둘 수 있다. */
private class StallableResponse : MockHttpServletResponse() {
    private val request = MockHttpServletRequest().apply { isAsyncSupported = true }
    private val stalled = CountDownLatch(1)
    private val resumed = CountDownLatch(1)

    @Volatile
    private var shouldStall = false

    fun receive(connection: RealtimeConnection) {
        val webRequest = StandardServletAsyncWebRequest(request, this)
        WebAsyncUtils.getAsyncManager(request).setAsyncWebRequest(webRequest)
        val openEventStream = EventStreamController::class.java.methods.first { it.name == "openEventStream" }
        ResponseBodyEmitterReturnValueHandler(listOf(StringHttpMessageConverter(), MappingJackson2HttpMessageConverter()))
            .handleReturnValue(connection.emitter, MethodParameter(openEventStream, -1), ModelAndViewContainer(), webRequest)
    }

    override fun flushBuffer() {
        if (shouldStall) {
            stalled.countDown()
            resumed.await()
        }
        super.flushBuffer()
    }

    fun stallNextWrite() {
        shouldStall = true
    }

    fun awaitStalledWrite() = assertThat(stalled.await(5, TimeUnit.SECONDS)).isTrue()

    fun resume() = resumed.countDown()

    fun countHeartbeats(): Int = contentAsString.split("event:heartbeat").size - 1

    fun isEnded(): Boolean = WebAsyncUtils.getAsyncManager(request).hasConcurrentResult()

    fun onEnd(action: () -> Unit) = (request.asyncContext as MockAsyncContext).addDispatchHandler(action)
}
