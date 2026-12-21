package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import java.time.Duration;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;

public final class LinkCrawlFailedJobRetryPolicy {
    public static final int MAX_FAILURE_COUNT = 3;
    public static final int BATCH_SIZE = 50;
    private static final Duration BACKOFF = Duration.ofMinutes(30);

    private LinkCrawlFailedJobRetryPolicy() {}

    public static Instant retryableBefore(Instant now) {
        return now.minus(BACKOFF);
    }

    public static PageRequest pageRequest() {
        return PageRequest.of(0, BATCH_SIZE);
    }

    public static boolean canRetryAutomatically(LinkCrawlFailedJob failedJob, Instant now) {
        return failedJob.getResolvedAt() == null
                && failedJob.getBatch().getActive()
                && failedJob.getFailureCount() < MAX_FAILURE_COUNT
                && !failedJob.getLastFailedAt().plus(BACKOFF).isAfter(now);
    }
}
