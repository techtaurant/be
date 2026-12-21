package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LinkBatchScheduler {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository;
    private final LinkBatchRunService linkBatchRunService;

    @Scheduled(fixedDelay = 60_000L)
    public void runDueBatches() {
        runDueBatches(Instant.now());
    }

    /**
     * 미해소 실패 잡만 주기적으로 자동 재시도한다. 외부 사이트 부담을 줄이기 위해 보수적인 주기(30분)를 사용한다.
     */
    @Scheduled(fixedDelay = 1_800_000L)
    public void retryUnresolvedFailedJobs() {
        linkBatchRunService.retryAllUnresolvedFailedJobs();
    }

    void runDueBatches(Instant now) {
        List<LinkCrawlBatch> dueBatches = linkCrawlBatchRepository.findAllByActiveTrue().stream()
                .filter(batch -> shouldRun(batch, now))
                .toList();
        for (LinkCrawlBatch batch : dueBatches) {
            UUID batchId = batch.getId();
            if (batchId != null) {
                linkBatchRunService.run(batchId, LinkCrawlRunTriggerType.SCHEDULED);
            }
        }
    }

    boolean shouldRun(LinkCrawlBatch batch, Instant now) {
        CronExpression cronExpression;
        try {
            cronExpression = CronExpression.parse(batch.getCronExpression());
        } catch (Throwable exception) {
            return false;
        }
        ZonedDateTime nowUtc = ZonedDateTime.ofInstant(now, ZoneOffset.UTC);
        Instant lastTriggeredAt = batch.getLastTriggeredAt();
        ZonedDateTime referenceTime = lastTriggeredAt == null
                ? nowUtc.minusMinutes(1)
                : ZonedDateTime.ofInstant(lastTriggeredAt, ZoneOffset.UTC);

        ZonedDateTime nextExecution = cronExpression.next(referenceTime);
        if (nextExecution == null) {
            return false;
        }
        return !nextExecution.isAfter(nowUtc);
    }
}
