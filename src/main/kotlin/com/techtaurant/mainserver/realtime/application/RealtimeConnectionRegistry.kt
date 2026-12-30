package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.config.REALTIME_SEND_TASK_EXECUTOR
import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.realtime.dto.EmptyEventResponse
import com.techtaurant.mainserver.realtime.dto.RoomOnlineCountPayload
import com.techtaurant.mainserver.realtime.enums.RealtimeStatus
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.event.ContextClosedEvent
import org.springframework.context.event.EventListener
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

@Component
class RealtimeConnectionRegistry(
    private val realtimeProperties: RealtimeProperties,
    private val roomOnlineCounter: RoomOnlineCounter,
    @Qualifier(REALTIME_SEND_TASK_EXECUTOR) private val sendExecutor: Executor,
) {
    private val connections = ConcurrentHashMap<RealtimeConnectionKey, RealtimeConnection>()

    fun openConnection(
        userId: UUID,
        connectionId: UUID,
        roomId: UUID? = null,
        postId: UUID? = null,
        linkId: UUID? = null,
        sendWithinTimeout: (send: () -> Unit) -> Unit = { send -> send() },
    ): RealtimeConnection {
        val connection =
            RealtimeConnection(
                key = RealtimeConnectionKey(userId, connectionId),
                screen = RealtimeScreen(roomId, postId, linkId),
                lifetime = randomLifetime(),
                connectedEvent = createConnectedEvent(),
                sendExecutor = sendExecutor,
                onSendFailure = ::remove,
                sendWithinTimeout = sendWithinTimeout,
            )
        connection.emitter.onCompletion { remove(connection) }

        val previousConnection = registerWithinLimit(connection)
        previousConnection?.close()
        sendChangedOnlineCounts(listOf(connection))

        connection.startSending()
        return connection
    }

    fun countOpenConnections(): Int = connections.size

    fun findConnectedUserIds(): Set<UUID> = connections.keys.map { it.userId }.toSet()

    fun findConnectedUserIds(userIds: Set<UUID>): Set<UUID> = connections.keys.map { it.userId }.filter { it in userIds }.toSet()

    fun hasViewingConnection(): Boolean = connections.values.any { it.screen != RealtimeScreen() }

    fun sendToUsers(
        userIds: Set<UUID>,
        event: RealtimeEvent,
    ) = sendToAudience(RealtimeAudience(userIds), event)

    fun sendToAudience(
        audience: RealtimeAudience,
        event: RealtimeEvent,
    ) = connections.values.filter { it in audience }.forEach { connection ->
        send(connection, SseEmitter.event().name(event.name).data(event.data, MediaType.APPLICATION_JSON))
    }

    fun sendHeartbeats() =
        connections.values.forEach { connection ->
            send(connection, SseEmitter.event().name("heartbeat").data(EmptyEventResponse(), MediaType.APPLICATION_JSON))
        }

    fun sendRoomOnlineCounts() {
        roomOnlineCounter.removeExpired(Instant.now())
        sendChangedOnlineCounts(connections.values)
    }

    // 톰캣은 열린 요청이 끝나기를 기다렸다 종료하므로, 그 대기보다 먼저 오는 이벤트에서 닫는다.
    @EventListener(ContextClosedEvent::class)
    fun closeAllConnections() = connections.values.forEach { it.close() }

    // 확인과 등록을 나누면 동시에 열 때 한도를 넘는다.
    private fun registerWithinLimit(connection: RealtimeConnection): RealtimeConnection? =
        synchronized(connections) {
            val isReconnecting = connections.containsKey(connection.key)
            if (!isReconnecting && isLimitReached(connection.key.userId)) {
                throw ApiException(RealtimeStatus.CONNECTION_LIMIT_EXCEEDED)
            }
            roomOnlineCounter.openConnection(connection.key, connection.screen.roomId)
            connections.put(connection.key, connection)
        }

    // 세고 보내는 사이에 다른 스레드가 끼면 이전 수가 나중에 도착한다.
    @Synchronized
    private fun sendChangedOnlineCounts(targets: Collection<RealtimeConnection>) {
        val roomViewers = targets.mapNotNull { connection -> connection.screen.roomId?.let { connection to it } }
        val roomIds = roomViewers.map { (_, roomId) -> roomId }.toSet()
        val onlineCountByRoomId = roomOnlineCounter.countOnlineUsersByRoomIds(roomIds, Instant.now())

        roomViewers.forEach { (connection, roomId) ->
            val onlineCount = onlineCountByRoomId.getValue(roomId)
            if (connection.sentOnlineCount == onlineCount) return@forEach

            connection.sentOnlineCount = onlineCount
            val payload = RoomOnlineCountPayload(roomId, onlineCount)
            send(connection, SseEmitter.event().name("room-online-count-changed").data(payload, MediaType.APPLICATION_JSON))
        }
    }

    private fun isLimitReached(userId: UUID): Boolean =
        connections.size >= realtimeProperties.maxConnections ||
            connections.keys.count { it.userId == userId } >= realtimeProperties.maxConnectionsPerUser

    private fun createConnectedEvent(): SseEmitter.SseEventBuilder =
        SseEmitter.event()
            .reconnectTime(RECONNECT_DELAY_MILLIS.random())
            .name("connected")
            .data(EmptyEventResponse(), MediaType.APPLICATION_JSON)

    private fun send(
        connection: RealtimeConnection,
        event: SseEmitter.SseEventBuilder,
    ) {
        if (!connection.enqueue(event)) {
            remove(connection)
            connection.close()
        }
    }

    // 같은 키로 새로 등록된 연결은 남긴다.
    // 지우기와 끊김 기록 사이에 다시 열리면 새 연결이 끊긴 것으로 남으므로 등록과 같은 잠금을 쓴다.
    fun remove(connection: RealtimeConnection) =
        synchronized(connections) {
            if (connections.remove(connection.key, connection)) {
                roomOnlineCounter.disconnectConnection(connection.key, Instant.now())
            }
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
