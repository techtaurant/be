package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.realtime.application.RealtimeConnectionRegistry
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/events")
class EventStreamController(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
) : EventStreamControllerDocs {
    @GetMapping("/stream")
    override fun openEventStream(
        @AuthenticationPrincipal userId: UUID,
        @RequestParam connectionId: UUID,
    ): SseEmitter = realtimeConnectionRegistry.openConnection(userId, connectionId).emitter
}
