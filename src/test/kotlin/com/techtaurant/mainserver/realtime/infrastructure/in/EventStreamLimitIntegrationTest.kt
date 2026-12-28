package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.micrometer.core.instrument.MeterRegistry
import io.restassured.RestAssured
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import java.util.UUID

@DisplayName("실시간 연결 한도와 지표 통합 테스트")
class EventStreamLimitIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var meterRegistry: MeterRegistry

    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Test
    @DisplayName("한 사용자가 열한 번째 연결을 열면 503 JSON 오류를 받고 열려 있던 연결은 그대로이며, 다른 사용자는 연결을 열 수 있다")
    fun openEventStream_userLimitExceeded_returnsServiceUnavailable() {
        // Given
        repeat(10) { openConnected() }

        // When
        val response = client.open(accessToken)

        // Then
        assertThat(response.statusCode).isEqualTo(503)
        assertThat(response.contentType).startsWith(MediaType.APPLICATION_JSON_VALUE)
        assertThat(JsonPath.from(response.readUntilEnd()).getInt("status")).isEqualTo(14001)
        assertThat(connectionRegistry.countOpenConnections()).isEqualTo(10)
        val otherUser = testUserRepository.saveTestUser()
        assertThat(client.open(jwtTokenProvider.accessTokenOf(otherUser)).statusCode).isEqualTo(200)
    }

    @Test
    @DisplayName("한도를 채운 사용자도 이미 쓰는 connectionId로는 다시 연결할 수 있다")
    fun openEventStream_reusedConnectionIdAtUserLimit_replacesConnection() {
        // Given
        val connectionId = UUID.randomUUID()
        val previousStream = openConnected(connectionId)
        repeat(9) { openConnected() }

        // When
        openConnected(connectionId)

        // Then
        previousStream.readUntilEnd()
        awaitAsyncRequests(10)
        assertThat(connectionRegistry.countOpenConnections()).isEqualTo(10)
    }

    @Test
    @DisplayName("연결을 열고 닫으면 열린 연결 수 지표가 따라 바뀐다")
    fun realtimeConnectionsGauge_openAndClose_followsOpenConnections() {
        // Given
        openConnected()
        val closingStream = openConnected()
        assertThat(findConnectionsGaugeValue()).isEqualTo(2.0)

        // When
        closingStream.close()

        // Then
        await().until {
            connectionRegistry.sendHeartbeats()
            findConnectionsGaugeValue() == 1.0
        }
    }

    @Test
    @DisplayName("API 문서는 실시간 연결 열기의 503 응답에 연결 한도 초과 예시를 싣는다")
    fun openEventStream_apiDocs_exposesConnectionLimitExample() {
        // When
        val apiDocs = jacksonObjectMapper().readTree(RestAssured.get("/v3/api-docs").asString())

        // Then
        val responses = apiDocs.at("/paths/~1api~1events~1stream/get/responses")
        val examples = responses.at("/503/content/application~1json/examples")
        assertThat(examples.map { it.at("/value/status").asInt() }).contains(14001)
    }

    private fun findConnectionsGaugeValue(): Double? = meterRegistry.find("realtime.connections").gauge()?.value()
}
