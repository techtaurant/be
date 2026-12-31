package com.techtaurant.mainserver.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.ThreadPoolExecutor

const val LINK_PREVIEW_TASK_EXECUTOR = "linkPreviewTaskExecutor"

@Configuration(proxyBeanMethods = false)
class LinkPreviewConfig {
    @Bean(name = [LINK_PREVIEW_TASK_EXECUTOR], defaultCandidate = false)
    fun linkPreviewTaskExecutor(): ThreadPoolTaskExecutor =
        ThreadPoolTaskExecutor().apply {
            corePoolSize = 2
            maxPoolSize = 2
            queueCapacity = 100
            setThreadNamePrefix("link-preview-")
            setRejectedExecutionHandler(ThreadPoolExecutor.DiscardPolicy())
        }
}
