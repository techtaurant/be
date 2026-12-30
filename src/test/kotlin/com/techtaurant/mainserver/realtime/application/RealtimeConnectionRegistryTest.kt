package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.config.RealtimeProperties
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.function.Supplier

@DisplayName("실시간 연결 등록부의 서버 한도")
class RealtimeConnectionRegistryTest {
    @Test
    @DisplayName("서버 한도를 넘은 사용자의 연결만 거절하고 하나가 닫히면 다시 연다")
    fun openConnection_serverLimitExceeded_rejectsUntilConnectionCloses() {
        // Given
        val registry = RealtimeConnectionRegistry(RealtimeProperties(maxConnections = 3), RoomOnlineCounter()) { it.run() }
        val connections = List(3) { registry.openForNewUser() }

        // When & Then
        assertThatThrownBy { registry.openForNewUser() }
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.status.getCustomStatusCode()).isEqualTo(14001) }

        // 서블릿 컨테이너가 없는 단위 테스트에서는 닫힌 연결이 심장 박동의 전송 실패로 빠진다.
        connections.first().close()
        registry.sendHeartbeats()
        assertThatCode { registry.openForNewUser() }.doesNotThrowAnyException()
    }

    @Test
    @DisplayName("한도가 하나 남았을 때 두 연결을 동시에 열면 하나만 열린다")
    fun openConnection_concurrentlyAtLastSlot_opensOnlyOne() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(500) {
                // Given
                val registry = RealtimeConnectionRegistry(RealtimeProperties(maxConnections = 1), RoomOnlineCounter()) { it.run() }
                val startTogether = CyclicBarrier(2)
                val openConnection =
                    Callable {
                        startTogether.await()
                        runCatching { registry.openForNewUser() }
                    }

                // When
                val attempts = executor.invokeAll(List(2) { openConnection }).map { it.get() }

                // Then
                assertThat(attempts.count { it.isSuccess }).isEqualTo(1)
                assertThat(registry.countOpenConnections()).isEqualTo(1)
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    @DisplayName("서버가 종료되면 열린 연결을 모두 닫는다")
    fun applicationContextClosed_openConnections_closesAll() {
        // Given
        val registry = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { it.run() }
        val applicationContext = AnnotationConfigApplicationContext()
        applicationContext.registerBean(RealtimeConnectionRegistry::class.java, Supplier { registry })
        applicationContext.refresh()
        repeat(2) { registry.openForNewUser() }

        // When
        applicationContext.close()

        // Then
        // 서블릿 컨테이너가 없는 단위 테스트에서는 닫힌 연결이 심장 박동의 전송 실패로 빠진다.
        registry.sendHeartbeats()
        assertThat(registry.countOpenConnections()).isZero()
    }

    private fun RealtimeConnectionRegistry.openForNewUser() = openConnection(UUID.randomUUID(), UUID.randomUUID())
}
