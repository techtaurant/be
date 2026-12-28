package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.ServerErrorLogRecorder
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler

@DisplayName("실시간 연결 심장 박동 통합 테스트")
class RealtimeHeartbeatIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var heartbeatScheduler: RealtimeHeartbeatScheduler

    @Test
    @DisplayName("심장 박동을 보내면 열린 연결이 heartbeat 이벤트를 받는다")
    fun sendHeartbeats_openConnection_receivesHeartbeat() {
        // Given
        val stream = openConnected()

        // When
        heartbeatScheduler.sendHeartbeats()

        // Then
        val event = stream.nextEvent()
        assertThat(event.name).isEqualTo("heartbeat")
        assertThat(event.data).isEqualTo("{}")
    }

    @Test
    @DisplayName("클라이언트가 먼저 끊으면 심장 박동 뒤 열린 연결에서 빠지고 ERROR 로그가 남지 않는다")
    fun sendHeartbeats_disconnectedClient_removesConnectionWithoutErrorLog() {
        ServerErrorLogRecorder().use { errorLogs ->
            // Given
            val stream = openConnected()
            assertThat(connectionRegistry.countOpenConnections()).isEqualTo(1)
            stream.close()

            // When
            await().until {
                heartbeatScheduler.sendHeartbeats()
                connectionRegistry.countOpenConnections() == 0
            }

            // Then
            awaitAsyncRequests(0)
            assertThat(errorLogs.messages).isEmpty()
        }
    }

    @Test
    @DisplayName("기존 예약 작업은 Spring Boot 기본 스케줄러를 그대로 쓴다")
    fun defaultTaskScheduler_withHeartbeatScheduler_isKept() {
        // When
        val defaultScheduler = applicationContext.getBean("taskScheduler", ThreadPoolTaskScheduler::class.java)

        // Then
        assertThat(defaultScheduler.threadNamePrefix).isEqualTo("scheduling-")
    }
}
