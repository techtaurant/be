package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobRetryResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlRunResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class LinkBatchRunService {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository;
    private final LinkCrawlRunRepository linkCrawlRunRepository;
    private final LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;
    private final LinkCrawlRunExecutor linkCrawlRunExecutor;
    private final LinkCrawlFailedJobRetryService linkCrawlFailedJobRetryService;
    private final LinkDocumentFetcher linkDocumentFetcher;
    private final TransactionOperations transactionOperations;

    private final LinkCrawlDocumentParser crawlDocumentParser;

    public LinkBatchRunService(
            LinkCrawlBatchRepository linkCrawlBatchRepository,
            LinkCrawlRunRepository linkCrawlRunRepository,
            LinkCrawlFailedJobRepository linkCrawlFailedJobRepository,
            LinkCrawlRunExecutor linkCrawlRunExecutor,
            LinkCrawlFailedJobRetryService linkCrawlFailedJobRetryService,
            LinkDocumentFetcher linkDocumentFetcher,
            TransactionOperations transactionOperations) {
        this.linkCrawlBatchRepository = linkCrawlBatchRepository;
        this.linkCrawlRunRepository = linkCrawlRunRepository;
        this.linkCrawlFailedJobRepository = linkCrawlFailedJobRepository;
        this.linkCrawlRunExecutor = linkCrawlRunExecutor;
        this.linkCrawlFailedJobRetryService = linkCrawlFailedJobRetryService;
        this.linkDocumentFetcher = linkDocumentFetcher;
        this.transactionOperations = transactionOperations;
        this.crawlDocumentParser = new LinkCrawlDocumentParser(linkDocumentFetcher);
    }

    public LinkBatchRunResponse run(UUID batchId) {
        return run(batchId, LinkCrawlRunTriggerType.MANUAL);
    }

    public LinkBatchRunResponse run(UUID batchId, LinkCrawlRunTriggerType triggerType) {
        UUID runId = createRun(batchId, triggerType);
        try {
            return linkCrawlRunExecutor.execute(runId);
        } catch (Exception exception) {
            ApiException apiException = LinkCrawlErrorMapper.toApiException(exception);
            transactionOperations.execute(status -> {
                linkCrawlRunExecutor.markRunFailed(runId, apiException);
                return null;
            });
            throw apiException;
        }
    }

    @Transactional(readOnly = true)
    public List<LinkCrawlRunResponse> getRuns(UUID batchId) {
        if (!linkCrawlBatchRepository.existsById(batchId)) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_FOUND);
        }

        List<LinkCrawlRun> runs = linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(batchId);
        if (runs.isEmpty()) {
            return Collections.emptyList();
        }

        List<UUID> runIds =
                runs.stream().map(LinkCrawlRun::getId).filter(Objects::nonNull).toList();
        Set<UUID> runIdsWithUnresolved = linkCrawlFailedJobRepository.findRunIdsWithUnresolvedJobs(runIds);
        return runs.stream()
                .map(run -> LinkCrawlRunResponse.from(run, runIdsWithUnresolved.contains(run.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LinkCrawlFailedJobResponse> getUnresolvedFailedJobs(UUID runId) {
        if (!linkCrawlRunRepository.existsById(runId)) {
            throw new ApiException(LinkStatus.LINK_CRAWL_RUN_NOT_FOUND);
        }

        return linkCrawlFailedJobRepository.findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(runId).stream()
                .map(LinkCrawlFailedJobResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LinkCrawlFailedJobResponse> getBatchFailedJobs(UUID batchId, Boolean resolved) {
        if (!linkCrawlBatchRepository.existsById(batchId)) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_FOUND);
        }

        return linkCrawlFailedJobRepository.findAllByBatchIdFilteredByResolution(batchId, resolved).stream()
                .map(LinkCrawlFailedJobResponse::from)
                .toList();
    }

    public LinkCrawlFailedJobRetryResponse retryRunFailedJobs(UUID runId) {
        return linkCrawlFailedJobRetryService.retryRunFailedJobs(runId);
    }

    public void retryAllUnresolvedFailedJobs() {
        retryAllUnresolvedFailedJobs(Instant.now());
    }

    public void retryAllUnresolvedFailedJobs(Instant now) {
        linkCrawlFailedJobRetryService.retryAllUnresolvedFailedJobs(now);
    }

    public void validateCrawlable(LinkCrawlBatch batch) {
        String pageUrl =
                crawlDocumentParser.buildPageUrl(batch.getBaseUrl(), batch.getPageUriTemplate(), batch.getStartPage());
        Document document = crawlDocumentParser.fetchPageOrNull(pageUrl);
        if (document == null) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE);
        }
        boolean hasCrawlableItem = document.select(batch.getItemSelector()).stream()
                .anyMatch(item -> crawlDocumentParser.extractSnapshot(item, batch, pageUrl) != null);

        if (!hasCrawlableItem) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE);
        }
    }

    private UUID createRun(UUID batchId, LinkCrawlRunTriggerType triggerType) {
        UUID runId = transactionOperations.execute(status -> {
            LinkCrawlBatch batch = linkCrawlBatchRepository
                    .findById(batchId)
                    .orElseThrow(() -> new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_FOUND));

            Instant startedAt = Instant.now();
            LinkCrawlRun savedRun = linkCrawlRunRepository.save(LinkCrawlRun.builder()
                    .batch(batch)
                    .triggerType(triggerType)
                    .status(LinkCrawlRunStatus.COMPLETED)
                    .startedAt(startedAt)
                    .finishedAt(startedAt)
                    .build());
            UUID savedRunId = savedRun.getId();
            if (savedRunId == null) {
                throw new ApiException(DefaultStatus.SERVER_ERROR, "실행 ID가 없습니다");
            }
            return savedRunId;
        });
        if (runId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "실행 이력을 생성하지 못했습니다");
        }
        return runId;
    }
}
