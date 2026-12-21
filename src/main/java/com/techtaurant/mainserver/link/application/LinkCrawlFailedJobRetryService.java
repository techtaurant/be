package com.techtaurant.mainserver.link.application;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobRetryResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class LinkCrawlFailedJobRetryService {
    private final LinkCrawlRunRepository linkCrawlRunRepository;
    private final LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;
    private final LinkCrawlLinkCollector linkCrawlLinkCollector;
    private final LinkDocumentFetcher linkDocumentFetcher;
    private final TransactionOperations transactionOperations;

    private final LinkCrawlDocumentParser crawlDocumentParser;

    public LinkCrawlFailedJobRetryService(
            LinkCrawlRunRepository linkCrawlRunRepository,
            LinkCrawlFailedJobRepository linkCrawlFailedJobRepository,
            LinkCrawlLinkCollector linkCrawlLinkCollector,
            LinkDocumentFetcher linkDocumentFetcher,
            TransactionOperations transactionOperations) {
        this.linkCrawlRunRepository = linkCrawlRunRepository;
        this.linkCrawlFailedJobRepository = linkCrawlFailedJobRepository;
        this.linkCrawlLinkCollector = linkCrawlLinkCollector;
        this.linkDocumentFetcher = linkDocumentFetcher;
        this.transactionOperations = transactionOperations;
        this.crawlDocumentParser = new LinkCrawlDocumentParser(linkDocumentFetcher);
    }

    public LinkCrawlFailedJobRetryResponse retryRunFailedJobs(UUID runId) {
        List<UUID> failedJobIds = findManualRetryFailedJobIds(runId);
        int resolvedCount = 0;
        for (UUID failedJobId : failedJobIds) {
            if (retryFailedJobById(failedJobId)) {
                resolvedCount++;
            }
        }
        LinkFailedJobRetrySummary retrySummary = summarizeRetryRun(runId);

        return LinkCrawlFailedJobRetryResponse.builder()
                .retriedCount(failedJobIds.size())
                .resolvedCount(resolvedCount)
                .stillUnresolvedCount(retrySummary.getStillUnresolvedCount())
                .runStatus(retrySummary.getRunStatus())
                .build();
    }

    public void retryAllUnresolvedFailedJobs(Instant now) {
        List<LinkCrawlFailedJob> retryableJobs = linkCrawlFailedJobRepository.findRetryableAutomaticJobs(
                LinkCrawlFailedJobRetryPolicy.MAX_FAILURE_COUNT,
                LinkCrawlFailedJobRetryPolicy.retryableBefore(now),
                LinkCrawlFailedJobRetryPolicy.pageRequest());

        List<UUID> failedJobIds = retryableJobs.stream()
                .map(LinkCrawlFailedJob::getId)
                .filter(Objects::nonNull)
                .toList();
        for (UUID failedJobId : failedJobIds) {
            retryFailedJobById(failedJobId, now);
        }
    }

    private List<UUID> findManualRetryFailedJobIds(UUID runId) {
        List<UUID> failedJobIds = transactionOperations.execute(status -> {
            if (!linkCrawlRunRepository.existsById(runId)) {
                throw new ApiException(LinkStatus.LINK_CRAWL_RUN_NOT_FOUND);
            }

            return linkCrawlFailedJobRepository
                    .findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(
                            runId, LinkCrawlFailedJobRetryPolicy.pageRequest())
                    .stream()
                    .map(LinkCrawlFailedJob::getId)
                    .filter(Objects::nonNull)
                    .toList();
        });
        return failedJobIds == null ? Collections.emptyList() : failedJobIds;
    }

    private boolean retryFailedJobById(UUID failedJobId) {
        return retryFailedJobById(failedJobId, null);
    }

    private boolean retryFailedJobById(UUID failedJobId, Instant automaticRetryAt) {
        LinkFailedJobRetryContext retryContext = loadRetryContextIfRetryable(failedJobId, automaticRetryAt);
        if (retryContext == null) {
            return false;
        }
        LinkSnapshotResult snapshotResult;
        try {
            snapshotResult = LinkSnapshotResult.builder()
                    .snapshot(resolveSnapshotForFailedJob(retryContext))
                    .build();
        } catch (Throwable exception) {
            snapshotResult = LinkSnapshotResult.builder().exception(exception).build();
        }

        return applyRetryResult(failedJobId, automaticRetryAt, snapshotResult);
    }

    /**
     * 외부 페이지를 가져오기 전에 재시도할 값어치가 있는 잡인지 확인한다.
     * 목록을 뽑은 뒤 다른 경로가 먼저 해소했을 수 있어, 여기서 걸러내지 않으면 이미 끝난 URL을 한 번 더 크롤하게 된다.
     */
    private LinkFailedJobRetryContext loadRetryContextIfRetryable(UUID failedJobId, Instant automaticRetryAt) {
        return transactionOperations.execute(status -> {
            LinkCrawlFailedJob failedJob =
                    linkCrawlFailedJobRepository.findById(failedJobId).orElse(null);
            if (failedJob == null) {
                return null;
            }
            if (!isRetryable(failedJob, automaticRetryAt)) {
                return null;
            }

            return LinkFailedJobRetryContext.from(failedJob);
        });
    }

    /**
     * 외부 fetch가 끝난 뒤 잡 상태를 다시 읽어 결과를 반영한다.
     * fetch 동안 상태가 바뀌었을 수 있으므로 저장 직전에 재시도 조건을 한 번 더 확인한다.
     */
    private boolean applyRetryResult(UUID failedJobId, Instant automaticRetryAt, LinkSnapshotResult snapshotResult) {
        Boolean isResolved = transactionOperations.execute(status -> {
            LinkCrawlFailedJob failedJob =
                    linkCrawlFailedJobRepository.findById(failedJobId).orElse(null);
            if (failedJob == null) {
                return false;
            }
            if (!isRetryable(failedJob, automaticRetryAt)) {
                return false;
            }

            if (snapshotResult.getException() == null) {
                return retryFailedJobWithSnapshot(failedJob, snapshotResult.getSnapshot());
            } else {
                markRetryFailure(failedJob, snapshotResult.getException());
                return false;
            }
        });
        return isResolved != null && isResolved;
    }

    /**
     * 이미 해소된 잡은 경로와 무관하게 재시도 대상이 아니다.
     * 배치 활성 여부와 재시도 상한·backoff는 자동 재시도에만 적용된다. 관리자가 직접 누른 재시도는 그 조건을 넘어서 시도한다.
     */
    private boolean isRetryable(LinkCrawlFailedJob failedJob, Instant automaticRetryAt) {
        if (failedJob.getResolvedAt() != null) {
            return false;
        }

        return automaticRetryAt == null
                || LinkCrawlFailedJobRetryPolicy.canRetryAutomatically(failedJob, automaticRetryAt);
    }

    private boolean retryFailedJobWithSnapshot(LinkCrawlFailedJob failedJob, LinkSnapshot snapshot) {
        LinkCrawlBatch batch = failedJob.getBatch();
        LinkTagResolver tagResolver = linkCrawlLinkCollector.tagResolverFor(batch);

        try {
            linkCrawlLinkCollector.saveLinkAndResolveFailedJob(snapshot, batch, tagResolver);
            return true;
        } catch (Exception exception) {
            markRetryFailure(failedJob, exception);
            return false;
        }
    }

    private void markRetryFailure(LinkCrawlFailedJob failedJob, Throwable exception) {
        linkCrawlFailedJobRepository.recordRetryFailureIfUnresolved(
                requireNotNull(failedJob.getId()),
                LinkCrawlErrorMapper.toLinkCrawlErrorStatusCode(exception),
                LinkCrawlErrorMapper.toLinkCrawlErrorMessage(exception),
                Instant.now());
    }

    private LinkFailedJobRetrySummary summarizeRetryRun(UUID runId) {
        LinkFailedJobRetrySummary retrySummary = transactionOperations.execute(status -> {
            LinkCrawlRun run = findRunOrThrow(runId);
            int stillUnresolvedCount = (int) linkCrawlFailedJobRepository.countByLastRunIdAndResolvedAtIsNull(runId);
            return LinkFailedJobRetrySummary.builder()
                    .stillUnresolvedCount(stillUnresolvedCount)
                    .runStatus(run.currentStatus(stillUnresolvedCount > 0))
                    .build();
        });
        if (retrySummary == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "실패 잡 재시도 결과를 요약하지 못했습니다");
        }
        return retrySummary;
    }

    private LinkCrawlRun findRunOrThrow(UUID runId) {
        return linkCrawlRunRepository
                .findById(runId)
                .orElseThrow(() -> new ApiException(LinkStatus.LINK_CRAWL_RUN_NOT_FOUND));
    }

    private LinkSnapshot resolveSnapshotForFailedJob(LinkFailedJobRetryContext retryContext) {
        LinkSnapshot snapshot = crawlDocumentParser.extractSnapshotFromArticlePage(
                retryContext.getArticleUrl(), retryContext.getSelectors());
        if (snapshot == null) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE);
        }
        return snapshot;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkFailedJobRetryContext {
        @NonNull
        String articleUrl;

        @NonNull
        LinkCrawlSelectors selectors;

        public static LinkFailedJobRetryContext from(LinkCrawlFailedJob failedJob) {
            return LinkFailedJobRetryContext.builder()
                    .articleUrl(failedJob.getArticleUrl())
                    .selectors(LinkCrawlSelectors.from(failedJob.getBatch()))
                    .build();
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkFailedJobRetrySummary {
        int stillUnresolvedCount;

        @NonNull
        LinkCrawlRunStatus runStatus;
    }

    // Kotlin의 Result<LinkSnapshot>을 대신한다. 성공하면 snapshot만, 실패하면 exception만 채워진다.
    @Value
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkSnapshotResult {
        LinkSnapshot snapshot;

        Throwable exception;
    }
}
