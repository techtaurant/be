package com.techtaurant.mainserver.realtime.application

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.time.Duration
import java.util.UUID

data class RealtimeConnectionKey(val userId: UUID, val connectionId: UUID)

class RealtimeConnection(val key: RealtimeConnectionKey, lifetime: Duration) {
    val emitter = SseEmitter(lifetime.toMillis())

    init {
        // 시간이 다 됐을 때 complete()를 부르지 않으면 AsyncRequestTimeoutException이 ERROR로 남는다.
        emitter.onTimeout { close() }
    }

    fun send(event: SseEmitter.SseEventBuilder) = emitter.send(event)

    fun close() = emitter.complete()
}
