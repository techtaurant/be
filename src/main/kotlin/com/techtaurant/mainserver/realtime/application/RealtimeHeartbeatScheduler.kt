package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_HEARTBEAT_TASK_SCHEDULER
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class RealtimeHeartbeatScheduler(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
) {
    @Scheduled(fixedRate = 20_000L, scheduler = REALTIME_HEARTBEAT_TASK_SCHEDULER)
    fun sendHeartbeats() {
        realtimeConnectionRegistry.sendHeartbeats()
        realtimeConnectionRegistry.sendRoomOnlineCounts()
    }
}
