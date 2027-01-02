package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.ServerErrorLogRecorder
import com.techtaurant.mainserver.realtime.application.RealtimeEvent
import io.restassured.path.json.JsonPath
import jakarta.servlet.Filter
import jakarta.servlet.http.HttpServletResponse
import jakarta.servlet.http.HttpServletResponseWrapper
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.io.IOException
import java.util.UUID

@DisplayName("실시간 연결 통합 테스트")
class EventStreamIntegrationTest : RealtimeIntegrationTest() {
    @Test
    @DisplayName("로그인한 사용자가 연결하면 connected 이벤트와 다시 연결할 간격을 먼저 받는다")
    fun openEventStream_authenticated_receivesConnectedFirst() {
        // When
        val stream = client.open(accessToken)

        // Then
        assertThat(stream.statusCode).isEqualTo(200)
        assertThat(stream.contentType).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE)
        val firstEvent = stream.nextEvent()
        assertThat(firstEvent.name).isEqualTo("connected")
        assertThat(firstEvent.data).isEqualTo("{}")
        assertThat(firstEvent.retry).isBetween(2_000L, 10_000L)
    }

    @Test
    @DisplayName("로그인하지 않으면 연결이 열리지 않고 401을 받는다")
    fun openEventStream_unauthenticated_returnsUnauthorized() {
        // When
        val response = client.open(accessToken = null)

        // Then
        assertThat(response.statusCode).isEqualTo(401)
        assertThat(JsonPath.from(response.readUntilEnd()).getInt("status")).isEqualTo(3008)
    }

    @Test
    @DisplayName("connectionId가 없으면 Accept가 이벤트 스트림이어도 JSON으로 요청할 때와 같은 오류를 받는다")
    fun openEventStream_missingConnectionId_returnsSameErrorForAnyAccept() {
        // When
        val jsonResponse = client.open(accessToken, connectionId = null, accept = MediaType.APPLICATION_JSON_VALUE)
        val eventStreamResponse = client.open(accessToken, connectionId = null)

        // Then
        assertThat(eventStreamResponse.statusCode).isEqualTo(jsonResponse.statusCode)
        assertThat(JsonPath.from(eventStreamResponse.readUntilEnd()).getInt("status"))
            .isEqualTo(JsonPath.from(jsonResponse.readUntilEnd()).getInt("status"))
    }

    @Test
    @DisplayName("DB 연결 수보다 많은 실시간 연결이 열려 있어도 다른 API가 응답한다")
    fun openEventStream_moreThanDatabasePool_keepsOtherApisResponding() {
        // Given
        repeat(5) { openConnected() }

        // When
        val response = jwtTokenProvider.requestAs(user).get("/api/notifications/unread-count")

        // Then
        assertThat(response.statusCode).isEqualTo(200)
    }

    @Test
    @DisplayName("같은 connectionId로 다시 연결하면 이전 연결이 끝나고 새 연결 하나만 남는다")
    fun openEventStream_sameConnectionId_replacesPreviousConnection() {
        // Given
        val connectionId = UUID.randomUUID()
        val previousStream = openConnected(connectionId)

        // When
        openConnected(connectionId)

        // Then
        previousStream.readUntilEnd()
        awaitAsyncRequests(1)
        assertThat(connectionRegistry.countOpenConnections()).isEqualTo(1)
    }

    @Test
    @DisplayName("한 연결에 이벤트를 잇달아 보내면 보낸 순서대로 받는다")
    fun sendToUsers_consecutiveEvents_receivesInSentOrder() {
        // Given
        val stream = openConnected()
        val sentNames = (1..50).map { "event-$it" }

        // When
        sentNames.forEach { connectionRegistry.sendToUsers(setOf(user.id!!), RealtimeEvent(it, emptyMap<String, Any>())) }

        // Then
        // 20초마다 도는 심장 박동이 사이에 끼어들 수 있다.
        val receivedNames = generateSequence { stream.nextEvent().name }.filter { it != "heartbeat" }.take(50).toList()
        assertThat(receivedNames).isEqualTo(sentNames)
    }

    @Test
    @DisplayName("브라우저가 연결을 열자마자 끊어 첫 전송이 실패하면 심장 박동을 기다리지 않고 등록이 지워진다")
    fun openEventStream_firstSendFails_removesConnectionAtOnce() {
        // Given
        val disconnectBrowser =
            Filter { request, response, chain ->
                val disconnectedResponse =
                    object : HttpServletResponseWrapper(response as HttpServletResponse) {
                        override fun flushBuffer(): Unit = throw IOException("Broken pipe")
                    }
                chain.doFilter(request, disconnectedResponse)
            }
        val mockMvc = MockMvcBuilders.webAppContextSetup(applicationContext).addFilters<DefaultMockMvcBuilder>(disconnectBrowser).build()
        SecurityContextHolder.getContext().authentication = TestingAuthenticationToken(user.id, null)

        // When
        try {
            mockMvc.perform(get("/api/events/stream").param("connectionId", UUID.randomUUID().toString()))
        } finally {
            SecurityContextHolder.clearContext()
        }

        // Then
        assertThat(connectionRegistry.countOpenConnections()).isZero()
    }

    @Test
    @DisplayName("서버가 모든 연결을 닫으면 열린 연결이 모두 오류 없이 스트림의 끝을 받고 ERROR 로그가 남지 않는다")
    fun closeAllConnections_multipleConnections_endsEveryStreamWithoutErrorLog() {
        ServerErrorLogRecorder().use { errorLogs ->
            // Given
            val streams = List(3) { openConnected() }
            assertThat(connectionRegistry.countOpenConnections()).isEqualTo(3)

            // When
            connectionRegistry.closeAllConnections()

            // Then
            streams.forEach { assertThat(it.readUntilEnd()).doesNotContain("\"status\"") }
            await().until { connectionRegistry.countOpenConnections() == 0 }
            assertThat(errorLogs.messages).isEmpty()
        }
    }
}
