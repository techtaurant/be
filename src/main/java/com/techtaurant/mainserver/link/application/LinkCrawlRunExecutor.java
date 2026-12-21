package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class LinkCrawlRunExecutor {
    private final LinkCrawlRunRepository linkCrawlRunRepository;
    private final LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;
    private final LinkCrawlLinkCollector linkCrawlLinkCollector;
    private final LinkDocumentFetcher linkDocumentFetcher;
    private final TransactionOperations transactionOperations;

    private final LinkCrawlDocumentParser crawlDocumentParser;

    public LinkCrawlRunExecutor(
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

    LinkBatchRunResponse execute(UUID runId) {
        LinkBatchRunResponse runResponse = transactionOperations.execute(status -> {
            LinkCrawlRun run = findRunOrThrow(runId);
            LinkCrawlBatch batch = run.getBatch();
            LinkTagResolver tagResolver = linkCrawlLinkCollector.tagResolverFor(batch);
            LinkCrawlResult crawlResult = crawl(run, tagResolver);
            for (LinkFailedJobRecord failedJob : crawlResult.getFailedJobs()) {
                recordFailedJob(run, failedJob);
            }
            LinkBatchRunResponse result = crawlResult.getResponse();

            completeRun(run, result);
            return result;
        });
        if (runResponse == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "크롤 실행 결과가 없습니다");
        }
        return runResponse;
    }

    void markRunFailed(UUID runId, Throwable exception) {
        LinkCrawlRun run = linkCrawlRunRepository.findById(runId).orElse(null);
        if (run == null) {
            return;
        }
        run.setStatus(LinkCrawlRunStatus.FAILED);
        run.setErrorStatusCode(LinkCrawlErrorMapper.toLinkCrawlErrorStatusCode(exception));
        run.setErrorMessage(LinkCrawlErrorMapper.toLinkCrawlErrorMessage(exception));
        run.setFinishedAt(Instant.now());
        run.getBatch().setLastTriggeredAt(Instant.now());
        linkCrawlRunRepository.save(run);
    }

    private LinkCrawlResult crawl(LinkCrawlRun run, LinkTagResolver tagResolver) {
        LinkCrawlBatch batch = run.getBatch();
        LinkBatchRunResponse crawlResponse = emptyCrawlResponse();
        List<LinkFailedJobRecord> failedJobs = new ArrayList<>();
        Set<String> crawledArticleUrls = new LinkedHashSet<>();
        int page = batch.getStartPage();

        while (run.getTriggerType() != LinkCrawlRunTriggerType.CREATED || page <= batch.getEndPage()) {
            LinkPageCrawlResult pageResult = crawlPage(batch, tagResolver, page, crawledArticleUrls);
            CrawlStopCondition stopCondition = stopConditionFor(batch, page, pageResult);
            if (stopCondition == CrawlStopCondition.BEFORE_MERGE) {
                break;
            }

            crawlResponse = mergePageResult(crawlResponse, pageResult.getResponse());
            failedJobs.addAll(pageResult.getFailedJobs());
            if (stopCondition == CrawlStopCondition.AFTER_MERGE) {
                break;
            }
            page++;
        }

        return LinkCrawlResult.builder()
                .response(crawlResponse)
                .failedJobs(failedJobs)
                .build();
    }

    private LinkPageCrawlResult crawlPage(
            LinkCrawlBatch batch, LinkTagResolver tagResolver, int page, Set<String> crawledArticleUrls) {
        String pageUrl = crawlDocumentParser.buildPageUrl(batch.getBaseUrl(), batch.getPageUriTemplate(), page);
        Document document = crawlDocumentParser.fetchPageOrNull(pageUrl);
        if (document == null) {
            if (page == batch.getStartPage()) {
                throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE);
            } else {
                return emptyPageCrawlResult(false, true);
            }
        }
        Elements items = document.select(batch.getItemSelector());
        List<String> pageArticleUrls = items.stream()
                .map(item -> crawlDocumentParser.extractArticleUrl(item, batch, pageUrl))
                .filter(Objects::nonNull)
                .map(this::normalizeUrlForComparison)
                .distinct()
                .toList();

        if (pageArticleUrls.isEmpty()) {
            return emptyPageCrawlResult(false);
        }

        boolean hasNewUrlInRun =
                pageArticleUrls.stream().anyMatch(articleUrl -> !crawledArticleUrls.contains(articleUrl));
        if (!hasNewUrlInRun) {
            return emptyPageCrawlResult(false);
        }

        crawledArticleUrls.addAll(pageArticleUrls);
        LinkPageCrawlResult pageResult = emptyPageCrawlResult(false);

        for (Element item : items) {
            LinkCollectionResult collectionResult = collectLinkFromCrawledItem(item, batch, tagResolver, pageUrl);
            pageResult = recordCollectionResult(pageResult, collectionResult);
        }

        return pageResult.toBuilder()
                .pageUrl(pageUrl)
                .documentLocation(document.location())
                .build();
    }

    private CrawlStopCondition stopConditionFor(LinkCrawlBatch batch, int page, LinkPageCrawlResult pageResult) {
        if (pageResult.getIsFetchFailed()) {
            return CrawlStopCondition.BEFORE_MERGE;
        } else if (page > batch.getStartPage()
                && isRedirectedPage(pageResult.getPageUrl(), pageResult.getDocumentLocation())) {
            return CrawlStopCondition.BEFORE_MERGE;
        } else if (!pageResult.getHasNewUrls()) {
            return CrawlStopCondition.AFTER_MERGE;
        } else {
            return null;
        }
    }

    private LinkBatchRunResponse emptyCrawlResponse() {
        return LinkBatchRunResponse.builder()
                .collectedCount(0)
                .newLinkCount(0)
                .existingLinkCount(0)
                .skippedCount(0)
                .build();
    }

    private LinkPageCrawlResult emptyPageCrawlResult(boolean hasNewUrls) {
        return emptyPageCrawlResult(hasNewUrls, false);
    }

    private LinkPageCrawlResult emptyPageCrawlResult(boolean hasNewUrls, boolean isFetchFailed) {
        return LinkPageCrawlResult.builder()
                .response(emptyCrawlResponse())
                .failedJobs(Collections.emptyList())
                .hasNewUrls(hasNewUrls)
                .pageUrl("")
                .documentLocation("")
                .isFetchFailed(isFetchFailed)
                .build();
    }

    private LinkPageCrawlResult recordCollectionResult(LinkPageCrawlResult pageResult, LinkCollectionResult result) {
        LinkBatchRunResponse response = pageResult.getResponse();
        LinkBatchRunResponse updatedResponse;
        if (result instanceof LinkCollectionResult.CreatedNewLink) {
            updatedResponse = response.toBuilder()
                    .collectedCount(response.getCollectedCount() + 1)
                    .newLinkCount(response.getNewLinkCount() + 1)
                    .build();
        } else if (result instanceof LinkCollectionResult.ConnectedExistingLink
                || result instanceof LinkCollectionResult.UpdatedExistingLink) {
            updatedResponse = response.toBuilder()
                    .collectedCount(response.getCollectedCount() + 1)
                    .existingLinkCount(response.getExistingLinkCount() + 1)
                    .build();
        } else if (result instanceof LinkCollectionResult.Skipped) {
            updatedResponse = response.toBuilder()
                    .skippedCount(response.getSkippedCount() + 1)
                    .build();
        } else {
            updatedResponse = response.toBuilder()
                    .failedJobCount(response.getFailedJobCount() + 1)
                    .build();
        }

        List<LinkFailedJobRecord> updatedFailedJobs;
        if (result instanceof LinkCollectionResult.Failed failed) {
            updatedFailedJobs = new ArrayList<>(pageResult.getFailedJobs());
            updatedFailedJobs.add(failed.getFailedJob());
        } else {
            updatedFailedJobs = pageResult.getFailedJobs();
        }

        return pageResult.toBuilder()
                .response(updatedResponse)
                .hasNewUrls(pageResult.getHasNewUrls() || hasNewUrl(result))
                .failedJobs(updatedFailedJobs)
                .build();
    }

    private LinkBatchRunResponse mergePageResult(LinkBatchRunResponse crawlResponse, LinkBatchRunResponse pageResult) {
        return crawlResponse.toBuilder()
                .collectedCount(crawlResponse.getCollectedCount() + pageResult.getCollectedCount())
                .newLinkCount(crawlResponse.getNewLinkCount() + pageResult.getNewLinkCount())
                .existingLinkCount(crawlResponse.getExistingLinkCount() + pageResult.getExistingLinkCount())
                .skippedCount(crawlResponse.getSkippedCount() + pageResult.getSkippedCount())
                .failedJobCount(crawlResponse.getFailedJobCount() + pageResult.getFailedJobCount())
                .build();
    }

    private LinkCollectionResult collectLinkFromCrawledItem(
            Element item, LinkCrawlBatch batch, LinkTagResolver tagResolver, String pageUrl) {
        LinkSnapshot snapshot;
        try {
            snapshot = crawlDocumentParser.extractSnapshot(item, batch, pageUrl);
            if (snapshot == null) {
                return LinkCollectionResult.Skipped.INSTANCE;
            }
        } catch (Exception exception) {
            LinkFailedJobDraft failedJobDraft = crawlDocumentParser.extractFailedJobDraft(item, batch, pageUrl);
            if (failedJobDraft == null) {
                return LinkCollectionResult.Skipped.INSTANCE;
            }
            return LinkCollectionResult.Failed.builder()
                    .failedJob(LinkFailedJobRecord.builder()
                            .draft(failedJobDraft)
                            .exception(exception)
                            .build())
                    .build();
        }

        try {
            return switch (linkCrawlLinkCollector.saveLinkAndResolveFailedJob(snapshot, batch, tagResolver)) {
                case CREATED_NEW_LINK -> LinkCollectionResult.CreatedNewLink.INSTANCE;
                case CONNECTED_EXISTING_LINK -> LinkCollectionResult.ConnectedExistingLink.INSTANCE;
                case UPDATED_EXISTING_LINK -> LinkCollectionResult.UpdatedExistingLink.INSTANCE;
            };
        } catch (Exception exception) {
            return LinkCollectionResult.Failed.builder()
                    .failedJob(LinkFailedJobRecord.builder()
                            .draft(snapshot.toFailedJobDraft())
                            .exception(exception)
                            .build())
                    .build();
        }
    }

    private void completeRun(LinkCrawlRun run, LinkBatchRunResponse result) {
        run.setCollectedCount(result.getCollectedCount());
        run.setNewLinkCount(result.getNewLinkCount());
        run.setExistingLinkCount(result.getExistingLinkCount());
        run.setSkippedCount(result.getSkippedCount());
        run.setFailedJobCount(result.getFailedJobCount());
        run.setErrorStatusCode(null);
        run.setErrorMessage(null);
        run.setFinishedAt(Instant.now());
        run.setStatus(result.getFailedJobCount() == 0 ? LinkCrawlRunStatus.COMPLETED : LinkCrawlRunStatus.UNRESOLVED);
        run.getBatch().setLastTriggeredAt(Instant.now());
        linkCrawlRunRepository.save(run);
    }

    private LinkCrawlRun findRunOrThrow(UUID runId) {
        return linkCrawlRunRepository
                .findById(runId)
                .orElseThrow(() -> new ApiException(LinkStatus.LINK_CRAWL_RUN_NOT_FOUND));
    }

    private void recordFailedJob(LinkCrawlRun run, LinkFailedJobRecord failedJobRecord) {
        UUID batchId = run.getBatch().getId();
        if (batchId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "배치 ID가 없습니다");
        }
        UUID runId = run.getId();
        if (runId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "실행 ID가 없습니다");
        }
        String articleUrl =
                failedJobRecord.getDraft().toPersistableFailedJobDraft().getArticleUrl();

        markPreviousRunCarriedOver(batchId, articleUrl, runId);
        linkCrawlFailedJobRepository.recordFailure(
                batchId,
                articleUrl,
                runId,
                LinkCrawlErrorMapper.toLinkCrawlErrorStatusCode(failedJobRecord.getException()),
                LinkCrawlErrorMapper.toLinkCrawlErrorMessage(failedJobRecord.getException()),
                Instant.now());
    }

    /**
     * 미해소 실패 잡이 이번 실행으로 넘어오면 직전 실행에는 그 잡이 더 이상 연결되지 않아 거기서는 처리할 수 없다.
     * 해소로 보이지 않도록 직전 실행을 이월로 남긴다. 이미 해소된 잡이 다시 실패한 경우는 직전 실행이 이미 끝난 상태라 건드리지 않는다.
     */
    private void markPreviousRunCarriedOver(UUID batchId, String articleUrl, UUID runId) {
        LinkCrawlFailedJob existingFailedJob =
                linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(batchId, articleUrl);
        if (existingFailedJob == null) {
            return;
        }
        if (existingFailedJob.getResolvedAt() != null) {
            return;
        }

        LinkCrawlRun previousRun = existingFailedJob.getLastRun();
        UUID previousRunId = previousRun == null ? null : previousRun.getId();
        if (previousRunId == null) {
            return;
        }
        if (!previousRunId.equals(runId)) {
            linkCrawlRunRepository.markCarriedOver(previousRunId);
        }
    }

    private boolean isRedirectedPage(String pageUrl, String documentLocation) {
        if (UnicodeWhitespace.isBlank(documentLocation)) {
            return false;
        }

        return !normalizeUrlForComparison(pageUrl).equals(normalizeUrlForComparison(documentLocation));
    }

    private String normalizeUrlForComparison(String url) {
        String trimmedUrl = UnicodeWhitespace.trim(url);
        URI uri;
        try {
            uri = URI.create(trimmedUrl).normalize();
        } catch (Throwable exception) {
            uri = null;
        }
        if (uri == null) {
            return trimTrailingSlashes(trimmedUrl);
        }
        try {
            String path = uri.getPath();
            String normalizedPath = path == null ? null : trimTrailingSlashes(path);
            if (normalizedPath != null && UnicodeWhitespace.isBlank(normalizedPath)) {
                normalizedPath = null;
            }
            String scheme = uri.getScheme();
            String host = uri.getHost();
            URI normalizedUri = new URI(
                    scheme == null ? null : scheme.toLowerCase(Locale.ROOT),
                    uri.getUserInfo(),
                    host == null ? null : host.toLowerCase(Locale.ROOT),
                    uri.getPort(),
                    normalizedPath,
                    uri.getQuery(),
                    null);
            return trimTrailingSlashes(normalizedUri.toString());
        } catch (Throwable exception) {
            return trimTrailingSlashes(trimmedUrl);
        }
    }

    // Kotlin의 trimEnd('/')와 같이 끝에 붙은 '/'만 모두 떼어 낸다.
    private static String trimTrailingSlashes(String text) {
        int endIndex = text.length();
        while (endIndex > 0 && text.charAt(endIndex - 1) == '/') {
            endIndex--;
        }
        return text.substring(0, endIndex);
    }

    private boolean hasNewUrl(LinkCollectionResult result) {
        if (result instanceof LinkCollectionResult.CreatedNewLink
                || result instanceof LinkCollectionResult.ConnectedExistingLink
                || result instanceof LinkCollectionResult.Failed) {
            return true;
        } else {
            return false;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkCrawlResult {
        @NonNull
        LinkBatchRunResponse response;

        @NonNull
        List<LinkFailedJobRecord> failedJobs;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkPageCrawlResult {
        @NonNull
        LinkBatchRunResponse response;

        @NonNull
        List<LinkFailedJobRecord> failedJobs;

        boolean hasNewUrls;

        @NonNull
        String pageUrl;

        @NonNull
        String documentLocation;

        boolean isFetchFailed;
    }

    private enum CrawlStopCondition {
        BEFORE_MERGE,
        AFTER_MERGE,
    }

    private abstract static sealed class LinkCollectionResult
            permits LinkCollectionResult.CreatedNewLink,
                    LinkCollectionResult.ConnectedExistingLink,
                    LinkCollectionResult.UpdatedExistingLink,
                    LinkCollectionResult.Skipped,
                    LinkCollectionResult.Failed {
        static final class CreatedNewLink extends LinkCollectionResult {
            public static final CreatedNewLink INSTANCE = new CreatedNewLink();

            private CreatedNewLink() {}
        }

        static final class ConnectedExistingLink extends LinkCollectionResult {
            public static final ConnectedExistingLink INSTANCE = new ConnectedExistingLink();

            private ConnectedExistingLink() {}
        }

        static final class UpdatedExistingLink extends LinkCollectionResult {
            public static final UpdatedExistingLink INSTANCE = new UpdatedExistingLink();

            private UpdatedExistingLink() {}
        }

        static final class Skipped extends LinkCollectionResult {
            public static final Skipped INSTANCE = new Skipped();

            private Skipped() {}
        }

        @Value
        @EqualsAndHashCode(callSuper = false)
        @Builder(toBuilder = true)
        @Jacksonized
        @AllArgsConstructor(access = AccessLevel.PRIVATE)
        static final class Failed extends LinkCollectionResult {
            @NonNull
            LinkFailedJobRecord failedJob;
        }
    }
}
