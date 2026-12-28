package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.ServerErrorLogRecorder
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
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
