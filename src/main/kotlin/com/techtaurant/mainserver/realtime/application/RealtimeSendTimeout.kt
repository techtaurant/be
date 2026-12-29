package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.config.REALTIME_SEND_TIMEOUT_TASK_SCHEDULER
import com.techtaurant.mainserver.config.RealtimeProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.TaskScheduler
import org.springframework.stereotype.Component
import java.nio.channels.ClosedChannelException
import java.nio.channels.SocketChannel
import java.time.Instant

/** 느린 브라우저가 다른 사용자의 이벤트를 늦추지 않게 이벤트 하나를 보내는 시간을 제한한다. */
@Component
class RealtimeSendTimeout(
    private val realtimeProperties: RealtimeProperties,
    @Qualifier(REALTIME_SEND_TIMEOUT_TASK_SCHEDULER) private val taskScheduler: TaskScheduler,
) {
    fun sendWithinTimeout(
        socketChannel: SocketChannel?,
        send: () -> Unit,
    ) {
        if (socketChannel == null) return send()

        val attempt = SendAttempt(socketChannel)
        val expiration = taskScheduler.schedule(attempt::expire, Instant.now().plus(realtimeProperties.sendTimeout))
        try {
            send()
        } finally {
            attempt.finish()
            expiration.cancel(false)
        }
    }

    // cancel()은 이미 시작한 만료를 막지 못하므로, 끝났다는 표시와 끊기를 같은 잠금 안에서 한다.
    private class SendAttempt(private val socketChannel: SocketChannel) {
        private var isFinished = false

        @Synchronized
        fun finish() {
            isFinished = true
        }

        @Synchronized
        fun expire() {
            if (isFinished) return
            try {
                // close()와 달리 톰캣이 쓰기를 기다리는 스레드를 바로 깨운다.
                socketChannel.shutdownOutput()
            } catch (_: ClosedChannelException) {
                // 브라우저가 먼저 끊어 이미 닫혔다.
            }
        }
    }
}
