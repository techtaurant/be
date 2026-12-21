package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface LinkCrawlFailedJobRepositoryCustom {
    Optional<LinkCrawlFailedJob> findById(UUID id);

    List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(UUID runId);

    List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(UUID runId, Pageable pageable);

    long countByLastRunIdAndResolvedAtIsNull(UUID runId);

    List<LinkCrawlFailedJob> findRetryableAutomaticJobs(
            int maxFailureCount, Instant retryableBefore, Pageable pageable);

    List<LinkCrawlFailedJob> findAllByBatchIdFilteredByResolution(UUID batchId, Boolean resolved);

    LinkCrawlFailedJob findByBatchIdAndArticleUrl(UUID batchId, String articleUrl);

    Set<UUID> findRunIdsWithUnresolvedJobs(Collection<UUID> runIds);

    void recordFailure(
            UUID batchId,
            String articleUrl,
            UUID lastRunId,
            int errorStatusCode,
            String errorMessage,
            Instant failedAt);

    boolean markResolvedIfUnresolved(UUID batchId, String articleUrl, Instant resolvedAt);

    void recordRetryFailureIfUnresolved(UUID failedJobId, int errorStatusCode, String errorMessage, Instant failedAt);
}
