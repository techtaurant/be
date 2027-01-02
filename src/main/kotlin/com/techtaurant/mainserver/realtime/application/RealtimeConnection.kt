package com.techtaurant.mainserver.realtime.application

import org.springframework.http.server.ServerHttpResponse
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

data class RealtimeConnectionKey(val userId: UUID, val connectionId: UUID)

/** 연결이 지금 보는 화면. 방, 글, 링크 화면이 아니면 모두 null이다. */
data class RealtimeScreen(val roomId: UUID? = null, val postId: UUID? = null, val linkId: UUID? = null)

class RealtimeConnection(
    val key: RealtimeConnectionKey,
    val screen: RealtimeScreen,
    lifetime: Duration,
    connectedEvent: SseEmitter.SseEventBuilder,
    private val sendExecutor: Executor,
    private val onSendFailure: (RealtimeConnection) -> Unit,
    private val sendWithinTimeout: (send: () -> Unit) -> Unit,
) {
    val emitter: SseEmitter =
        object : SseEmitter(lifetime.toMillis()) {
            // 전송 제한 시간이 소켓을 끊으므로, 응답이 끝난 소켓을 다음 요청이 다시 쓰지 않게 한다.
            override fun extendResponse(outputMessage: ServerHttpResponse) {
                super.extendResponse(outputMessage)
                outputMessage.headers.setConnection("close")
            }
        }
    var sentOnlineCount: Int? = null
    private val pendingEvents = ArrayDeque<SseEmitter.SseEventBuilder>()
    private var isSending = false
    private var isClosed = false

    init {
        // 이 콜백이 끝나기 전에 complete()를 부르지 않으면 AsyncRequestTimeoutException이 ERROR로 남는다.
        emitter.onTimeout { emitter.complete() }
        // 여기서 끝내지 않으면 제한 시간에 끊긴 전송의 예외가 전역 예외 처리까지 가서 ERROR로 남는다.
        emitter.onError { emitter.complete() }
        emitter.send(connectedEvent)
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
            generateSequence { takeNextEvent() }.forEach { event -> sendWithinTimeout { emitter.send(event) } }
        } catch (_: IOException) {
            // 뒷정리는 서블릿 컨테이너가 하므로 complete()를 부르지 않는다.
            onSendFailure(this)
            return
        } catch (_: IllegalStateException) {
            onSendFailure(this)
            emitter.complete()
            return
        } catch (_: RejectedExecutionException) {
            // 제한 시간 스케줄러도 서버를 종료할 때만 거절한다.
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
