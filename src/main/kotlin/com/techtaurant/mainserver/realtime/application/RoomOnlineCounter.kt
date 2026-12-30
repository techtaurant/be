package com.techtaurant.mainserver.realtime.application

import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Component
class RoomOnlineCounter {
    private data class RoomViewer(val roomId: UUID, val disconnectedAt: Instant? = null) {
        fun isCounted(now: Instant): Boolean = disconnectedAt == null || !now.isAfter(disconnectedAt.plus(DISCONNECT_GRACE_PERIOD))
    }

    // 방 id가 아니라 연결로 기억해야 방을 옮긴 사람이 앞 방에 남지 않는다.
    private val viewersByConnectionKey = ConcurrentHashMap<RealtimeConnectionKey, RoomViewer>()

    fun openConnection(
        connectionKey: RealtimeConnectionKey,
        roomId: UUID?,
    ) {
        if (roomId == null) {
            viewersByConnectionKey.remove(connectionKey)
        } else {
            viewersByConnectionKey[connectionKey] = RoomViewer(roomId)
        }
    }

    fun disconnectConnection(
        connectionKey: RealtimeConnectionKey,
        disconnectedAt: Instant,
    ) {
        viewersByConnectionKey.computeIfPresent(connectionKey) { _, viewer -> viewer.copy(disconnectedAt = disconnectedAt) }
        removeOldestDisconnected(connectionKey.userId)
    }

    fun removeExpired(now: Instant) {
        viewersByConnectionKey.values.removeIf { !it.isCounted(now) }
    }

    fun countOnlineUsersByRoomIds(
        roomIds: Collection<UUID>,
        now: Instant,
    ): Map<UUID, Int> {
        val onlineCountByRoomId = countOnlineUsersByOnlineRoomIds(now)
        return roomIds.associateWith { onlineCountByRoomId[it] ?: 0 }
    }

    fun countOnlineUsersByOnlineRoomIds(now: Instant): Map<UUID, Int> =
        viewersByConnectionKey.entries
            .filter { it.value.isCounted(now) }
            .groupBy({ it.value.roomId }, { it.key.userId })
            .mapValues { (_, userIds) -> userIds.distinct().size }

    private fun removeOldestDisconnected(userId: UUID) {
        viewersByConnectionKey.entries
            .filter { it.key.userId == userId && it.value.disconnectedAt != null }
            .sortedByDescending { it.value.disconnectedAt }
            .drop(MAX_DISCONNECTED_PER_USER)
            .forEach { viewersByConnectionKey.remove(it.key) }
    }

    private companion object {
        val DISCONNECT_GRACE_PERIOD: Duration = Duration.ofSeconds(30)
        const val MAX_DISCONNECTED_PER_USER = 10
    }
}
