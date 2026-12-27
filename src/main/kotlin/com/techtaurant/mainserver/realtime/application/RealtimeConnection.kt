package com.techtaurant.mainserver.realtime.application

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

data class RealtimeConnectionKey(val userId: UUID, val connectionId: UUID)

class RealtimeConnection(
    val key: RealtimeConnectionKey,
    lifetime: Duration,
    connectedEvent: SseEmitter.SseEventBuilder,
    private val sendExecutor: Executor,
    private val onSendFailure: (RealtimeConnection) -> Unit,
) {
    val emitter = SseEmitter(lifetime.toMillis())
    private val pendingEvents = ArrayDeque(listOf(connectedEvent))
    private var isSending = false
    private var isClosed = false

    init {
        // 이 콜백이 끝나기 전에 complete()를 부르지 않으면 AsyncRequestTimeoutException이 ERROR로 남는다.
        emitter.onTimeout { emitter.complete() }
    }

    fun enqueue(event: SseEmitter.SseEventBuilder): Boolean {
        synchronized(pendingEvents) {
            if (isClosed || pendingEvents.size >= MAX_PENDING_EVENTS) return false
            pendingEvents.addLast(event)
        }
        startSending()
        return true
    }

    fun startSending() {
        synchronized(pendingEvents) {
            if (isSending) return
            isSending = true
        }
        try {
            sendExecutor.execute(::sendPendingEvents)
        } catch (_: RejectedExecutionException) {
            // 전송 실행기는 서버를 종료할 때만 거절한다.
            emitter.complete()
        }
    }

    // complete()는 멈춘 send()와 같은 잠금을 기다리므로, 보내는 중이면 보내던 스레드가 마저 닫는다.
    fun close() {
        val isIdle =
            synchronized(pendingEvents) {
                isClosed = true
                !isSending
            }
        if (isIdle) emitter.complete()
    }

    private fun sendPendingEvents() {
        try {
            generateSequence { takeNextEvent() }.forEach { emitter.send(it) }
        } catch (_: IOException) {
            // 뒷정리는 서블릿 컨테이너가 하므로 complete()를 부르지 않는다.
            onSendFailure(this)
            return
        } catch (_: IllegalStateException) {
            onSendFailure(this)
            emitter.complete()
            return
        }
        if (synchronized(pendingEvents) { isClosed }) emitter.complete()
    }

    private fun takeNextEvent(): SseEmitter.SseEventBuilder? =
        synchronized(pendingEvents) {
            if (isClosed) pendingEvents.clear()
            val nextEvent = pendingEvents.removeFirstOrNull()
            isSending = nextEvent != null
            nextEvent
        }

    private companion object {
        const val MAX_PENDING_EVENTS = 100
    }
}
