package com.techtaurant.mainserver.realtime.application

import org.springframework.stereotype.Component
import java.util.UUID

data class RealtimeEvent(val name: String, val data: Any)

data class RealtimeAudience(
    val userIds: Set<UUID> = emptySet(),
    val roomIds: Set<UUID> = emptySet(),
    val postId: UUID? = null,
    val linkIds: Set<UUID> = emptySet(),
    val excludedRoomId: UUID? = null,
) {
    operator fun contains(connection: RealtimeConnection): Boolean = !isExcluded(connection) && isIncluded(connection)

    private fun isExcluded(connection: RealtimeConnection): Boolean = excludedRoomId != null && connection.screen.roomId == excludedRoomId

    private fun isIncluded(connection: RealtimeConnection): Boolean =
        connection.key.userId in userIds ||
            connection.screen.roomId in roomIds ||
            (postId != null && connection.screen.postId == postId) ||
            connection.screen.linkId in linkIds
}

@Component
class RealtimeEventBroadcaster(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
) {
    fun broadcast(
        event: RealtimeEvent,
        audience: RealtimeAudience,
    ) = realtimeConnectionRegistry.sendToAudience(audience, event)
}
