package com.techtaurant.mainserver.link.application

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class LinkCanonicalUrlBackfillScheduler(
    private val backfillService: LinkCanonicalUrlBackfillService,
) {
    @Scheduled(fixedDelay = 60_000L)
    @SchedulerLock(name = "link-canonical-url-backfill", lockAtMostFor = "30m", lockAtLeastFor = "1m")
    fun backfill() {
        backfillService.backfill()
    }
}
