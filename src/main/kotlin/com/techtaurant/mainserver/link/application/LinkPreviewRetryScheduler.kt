package com.techtaurant.mainserver.link.application

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class LinkPreviewRetryScheduler(
    private val service: LinkPreviewService,
) {
    @Scheduled(fixedDelay = 60_000L)
    @SchedulerLock(name = "link-preview-retry", lockAtMostFor = "1m", lockAtLeastFor = "1m")
    fun retry() {
        service.retryPendingPreviews()
    }
}
