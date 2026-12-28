package com.techtaurant.mainserver.realtime

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import org.slf4j.LoggerFactory
import java.util.concurrent.CopyOnWriteArrayList

/** 만든 뒤부터 닫을 때까지 서버가 남긴 ERROR 로그를 모은다. */
class ServerErrorLogRecorder : AppenderBase<ILoggingEvent>(), AutoCloseable {
    val messages = CopyOnWriteArrayList<String>()
    private val rootLogger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger

    init {
        context = rootLogger.loggerContext
        start()
        rootLogger.addAppender(this)
    }

    override fun append(event: ILoggingEvent) {
        // 캐시된 다른 테스트 컨텍스트의 예약 작업도 같은 로거에 남긴다.
        val isScheduledJobLog = event.threadName.startsWith("scheduling-")
        if (event.level == Level.ERROR && !isScheduledJobLog) {
            messages += "${event.loggerName}: ${event.formattedMessage} ${event.throwableProxy?.className.orEmpty()}"
        }
    }

    override fun close() {
        rootLogger.detachAppender(this)
        stop()
    }
}
