package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.ServerErrorLogRecorder
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.context.TestPropertySource

@DisplayName("실시간 연결 수명 통합 테스트")
@TestPropertySource(properties = ["realtime.connection-lifetime=1s"])
class EventStreamLifetimeIntegrationTest : RealtimeIntegrationTest() {
    @Test
    @DisplayName("연결 수명이 끝나면 클라이언트는 오류 없이 스트림의 끝을 받고 ERROR 로그가 남지 않는다")
    fun openEventStream_lifetimeExpired_endsStreamWithoutErrorLog() {
        ServerErrorLogRecorder().use { errorLogs ->
            // When
            val remainingBody = openConnected().readUntilEnd()

            // Then
            assertThat(remainingBody).doesNotContain("\"status\"")
            assertThat(errorLogs.messages).isEmpty()
        }
    }
}
