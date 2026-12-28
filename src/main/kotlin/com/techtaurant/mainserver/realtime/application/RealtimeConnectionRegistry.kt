package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.realtime.dto.EmptyEventResponse
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Component
class RealtimeConnectionRegistry(
    private val realtimeProperties: RealtimeProperties,
) {
    private val connections = ConcurrentHashMap<RealtimeConnectionKey, RealtimeConnection>()

    fun openConnection(
        userId: UUID,
        connectionId: UUID,
    ): RealtimeConnection {
        val connection = RealtimeConnection(RealtimeConnectionKey(userId, connectionId), randomLifetime())
        connection.emitter.onCompletion { remove(connection) }

        val previousConnection = connections.put(connection.key, connection)
        previousConnection?.close()

        sendConnected(connection)
        return connection
    }

    fun countOpenConnections(): Int = connections.size

    fun closeAllConnections() = connections.values.forEach { it.close() }

    private fun sendConnected(connection: RealtimeConnection) {
        val connectedEvent =
            SseEmitter.event()
                .reconnectTime(RECONNECT_DELAY_MILLIS.random())
                .name("connected")
                .data(EmptyEventResponse(), MediaType.APPLICATION_JSON)
        send(connection, connectedEvent)
    }

    // 보내다 실패한 응답은 서블릿 컨테이너가 정리하므로 complete()를 부르지 않는다.
    private fun send(
        connection: RealtimeConnection,
        event: SseEmitter.SseEventBuilder,
    ) {
        try {
            connection.send(event)
        } catch (_: IOException) {
            remove(connection)
        } catch (_: IllegalStateException) {
            remove(connection)
        }
    }

    // 같은 키로 새로 등록된 연결은 남긴다.
    private fun remove(connection: RealtimeConnection) {
        connections.remove(connection.key, connection)
    }

    private fun randomLifetime(): Duration {
        val lifetimeMillis = realtimeProperties.connectionLifetime.toMillis()
        val spreadMillis = lifetimeMillis / LIFETIME_SPREAD_DIVISOR
        return Duration.ofMillis((lifetimeMillis - spreadMillis..lifetimeMillis + spreadMillis).random())
    }

    private companion object {
        const val LIFETIME_SPREAD_DIVISOR = 6
        val RECONNECT_DELAY_MILLIS = 2_000L..10_000L
    }
}
