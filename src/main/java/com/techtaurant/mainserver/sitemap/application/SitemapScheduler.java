package com.techtaurant.mainserver.sitemap.application;

import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SitemapScheduler {
    private final SitemapService sitemapService;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    @SchedulerLock(name = "sitemap-publication", lockAtMostFor = "10m", lockAtLeastFor = "1m")
    public void generate() {
        sitemapService.generate();
    }
}
