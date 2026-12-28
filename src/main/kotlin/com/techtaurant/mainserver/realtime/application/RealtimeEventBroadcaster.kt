package com.techtaurant.mainserver.realtime.application

import org.springframework.stereotype.Component
import java.util.UUID

data class RealtimeEvent(val name: String, val data: Any)

data class RealtimeAudience(val userIds: Set<UUID>)

@Component
class RealtimeEventBroadcaster(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
) {
    fun broadcast(
        event: RealtimeEvent,
        audience: RealtimeAudience,
    ) = realtimeConnectionRegistry.sendToUsers(audience.userIds, event)
}
