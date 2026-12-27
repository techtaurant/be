package com.techtaurant.mainserver.config

import com.techtaurant.mainserver.realtime.application.RealtimeConnectionRegistry
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.binder.MeterBinder
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler

const val REALTIME_HEARTBEAT_TASK_SCHEDULER = "realtimeHeartbeatTaskScheduler"
const val REALTIME_SEND_TASK_EXECUTOR = "realtimeSendTaskExecutor"
const val REALTIME_AFTER_COMMIT_TASK_EXECUTOR = "realtimeAfterCommitTaskExecutor"

@Configuration(proxyBeanMethods = false)
class RealtimeConfig {
    private val log = LoggerFactory.getLogger(RealtimeConfig::class.java)

    // defaultCandidate = false를 빼면 Spring Boot가 기본 스케줄러를 만들지 않아 기존 예약 작업이 이 스레드를 쓴다.
    @Bean(name = [REALTIME_HEARTBEAT_TASK_SCHEDULER], defaultCandidate = false)
    fun realtimeHeartbeatTaskScheduler(): ThreadPoolTaskScheduler =
        ThreadPoolTaskScheduler().apply {
            poolSize = 1
            setThreadNamePrefix("realtime-heartbeat-")
        }

    // 연결마다 전송 작업이 많아야 하나라 실행기의 대기열은 연결 수만큼만 찬다.
    @Bean(name = [REALTIME_SEND_TASK_EXECUTOR], defaultCandidate = false)
    fun realtimeSendTaskExecutor(): ThreadPoolTaskExecutor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 4
            setThreadNamePrefix("realtime-send-")
        }

    @Bean(name = [REALTIME_AFTER_COMMIT_TASK_EXECUTOR], defaultCandidate = false)
    fun realtimeAfterCommitTaskExecutor(): ThreadPoolTaskExecutor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 1
            maxPoolSize = 1
            queueCapacity = 1_000
            setThreadNamePrefix("realtime-after-commit-")
            setRejectedExecutionHandler { _, executor ->
                log.warn("Dropped realtime after-commit task: queueSize={}, isShutdown={}", executor.queue.size, executor.isShutdown)
            }
        }

    @Bean
    fun realtimeConnectionsMeterBinder(realtimeConnectionRegistry: RealtimeConnectionRegistry): MeterBinder =
        MeterBinder { meterRegistry ->
            Gauge.builder("realtime.connections", realtimeConnectionRegistry) { it.countOpenConnections().toDouble() }
                .description("지금 열린 실시간 연결 수")
                .register(meterRegistry)
        }
}
