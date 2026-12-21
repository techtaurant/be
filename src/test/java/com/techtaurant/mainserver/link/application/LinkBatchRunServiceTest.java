package com.techtaurant.mainserver.link.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobRetryResponse;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.application.TagWriteService;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

@DisplayName("LinkBatchRunService 테스트")
class LinkBatchRunServiceTest {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository = strictMock(LinkCrawlBatchRepository.class);
    private final LinkCrawlRunRepository linkCrawlRunRepository = mock(LinkCrawlRunRepository.class);
    private final LinkCrawlFailedJobRepository linkCrawlFailedJobRepository = mock(LinkCrawlFailedJobRepository.class);
    private final LinkRepository linkRepository = mock(LinkRepository.class);
    private final UserLinkRepository userLinkRepository = mock(UserLinkRepository.class);
    private final TagWriteService tagWriteService = mock(TagWriteService.class);
    private final StubLinkDocumentFetcher linkDocumentFetcher = new StubLinkDocumentFetcher();
    private final ImmediateTransactionOperations transactionOperations = new ImmediateTransactionOperations();
    private final LinkCrawlLinkCollector linkCrawlLinkCollector = new LinkCrawlLinkCollector(
            linkRepository, userLinkRepository, tagWriteService, linkCrawlFailedJobRepository);
    private final LinkCrawlRunExecutor linkCrawlRunExecutor = new LinkCrawlRunExecutor(
            linkCrawlRunRepository,
            linkCrawlFailedJobRepository,
            linkCrawlLinkCollector,
            linkDocumentFetcher,
            transactionOperations);
    private final LinkCrawlFailedJobRetryService linkCrawlFailedJobRetryService = new LinkCrawlFailedJobRetryService(
            linkCrawlRunRepository,
            linkCrawlFailedJobRepository,
            linkCrawlLinkCollector,
            linkDocumentFetcher,
            transactionOperations);
    private final LinkBatchRunService linkBatchRunService = new LinkBatchRunService(
            linkCrawlBatchRepository,
            linkCrawlRunRepository,
            linkCrawlFailedJobRepository,
            linkCrawlRunExecutor,
            linkCrawlFailedJobRetryService,
            linkDocumentFetcher,
            transactionOperations);

    private ArgumentCaptor<LinkCrawlRun> captureSavedRun() {
        return captureSavedRun(UUID.randomUUID());
    }

    private ArgumentCaptor<LinkCrawlRun> captureSavedRun(UUID runId) {
        ArgumentCaptor<LinkCrawlRun> savedRun = ArgumentCaptor.forClass(LinkCrawlRun.class);
        doAnswer(invocation -> {
                    LinkCrawlRun capturedRun = savedRun.getValue();
                    capturedRun.setId(runId);
                    return capturedRun;
                })
                .when(linkCrawlRunRepository)
                .save(savedRun.capture());
        doAnswer(invocation -> Optional.of(savedRun.getValue()))
                .when(linkCrawlRunRepository)
                .findById(runId);
        return savedRun;
    }

    @Test
    @DisplayName("크롤링 가능한 첫 페이지이면 검증을 통과한다")
    void validateCrawlablePassesWhenFirstPageCanBeCrawled() {
        LinkCrawlBatch batch = createBatch(".created-date");
        linkDocumentFetcher.html = crawlableHtml();

        linkBatchRunService.validateCrawlable(batch);

        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("점 구분 생성일이면 크롤링 가능 검증을 통과한다")
    void validateCrawlablePassesWhenCreatedAtUsesDottedDate() {
        LinkCrawlBatch batch = createBatch(".created-date");
        linkDocumentFetcher.html = crawlableHtml(
                "/article/metric-review", "Metric Review, 실행을 이끌다", "지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026. 6. 12");

        linkBatchRunService.validateCrawlable(batch);

        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("목록에 생성일이 없으면 아티클 상세 페이지에서 생성일을 수집한다")
    void validateCrawlablePassesWhenCreatedAtOnlyExistsOnArticlePage() {
        LinkCrawlBatch batch = createBatch(".created-date");
        linkDocumentFetcher.setHtml("https://example.com/articles?page=1", listHtmlWithoutCreatedAt());
        linkDocumentFetcher.setHtml("https://example.com/article/metric-review", articleDetailHtml());

        linkBatchRunService.validateCrawlable(batch);

        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("목록과 상세 페이지 모두 생성일이 없으면 검증이 실패한다")
    void validateCrawlableFailsWhenCreatedAtMissingOnBothListAndArticlePage() {
        LinkCrawlBatch batch = createBatch(".created-date");
        linkDocumentFetcher.setHtml("https://example.com/articles?page=1", listHtmlWithoutCreatedAt());
        linkDocumentFetcher.setHtml(
                "https://example.com/article/metric-review", "<html><body><div class=\"title\">상세</div></body></html>");

        ApiException exception = assertThrows(ApiException.class, () -> linkBatchRunService.validateCrawlable(batch));

        assertEquals(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED, exception.getStatus());
    }

    @Test
    @DisplayName("첫 페이지에 수집 가능한 항목이 없으면 검증이 실패한다")
    void validateCrawlableFailsWhenNoItemCanBeCrawled() {
        LinkCrawlBatch batch = createBatch(".created-date");
        linkDocumentFetcher.html = "<html><body></body></html>";

        ApiException exception = assertThrows(ApiException.class, () -> linkBatchRunService.validateCrawlable(batch));

        assertEquals(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE, exception.getStatus());
    }

    @Test
    @DisplayName("검증 중 생성일을 수집할 수 없으면 검증이 실패한다")
    void validateCrawlableFailsWhenCreatedAtCannotBeCollected() {
        LinkCrawlBatch batch = createBatch(".missing-date");
        linkDocumentFetcher.html = crawlableHtml();

        ApiException exception = assertThrows(ApiException.class, () -> linkBatchRunService.validateCrawlable(batch));

        assertEquals(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED, exception.getStatus());
    }

    @Test
    @DisplayName("실패 없이 완료되면 실행 이력이 COMPLETED 상태로 기록된다")
    void runRecordsCompletedRunWhenNoLinkFails() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        linkDocumentFetcher.setHtml("https://example.com/articles?page=1", crawlableHtml());
        ArgumentCaptor<LinkCrawlRun> savedRun = captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getNewLinkCount());
        assertEquals(0, response.getFailedJobCount());
        assertEquals(LinkCrawlRunStatus.COMPLETED, savedRun.getValue().getStatus());
        assertEquals(0, savedRun.getValue().getFailedJobCount());
        verify(linkCrawlFailedJobRepository, never()).recordFailure(any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("배치 생성 직후에는 마지막 페이지까지만 링크를 수집한다")
    void createdRunStopsAtEndPage() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 2);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        String thirdPageUrl = "https://example.com/articles?page=3";
        linkDocumentFetcher.setHtml(firstPageUrl, crawlableHtml());
        linkDocumentFetcher.setHtml(
                secondPageUrl, crawlableHtml("/article/valid", "정상 수집 글", "정상적으로 수집되는 글입니다.", "2026년 4월 21일"));
        linkDocumentFetcher.setHtml(
                thirdPageUrl, crawlableHtml("/article/ignored", "수집하지 않을 글", "endPage 밖의 글입니다.", "2026년 4월 22일"));
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/valid");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId, LinkCrawlRunTriggerType.CREATED);

        assertEquals(2, response.getNewLinkCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(secondPageUrl));
        assertEquals(0, linkDocumentFetcher.fetchCount(thirdPageUrl));
    }

    @Test
    @DisplayName("후속 수집은 마지막 페이지를 넘어 중복 링크 페이지에서 중단한다")
    void manualRunStopsAtDuplicatePageAfterEndPage() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 2);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        String thirdPageUrl = "https://example.com/articles?page=3";
        linkDocumentFetcher.setHtml(firstPageUrl, crawlableHtml());
        linkDocumentFetcher.setHtml(
                secondPageUrl, crawlableHtml("/article/valid", "정상 수집 글", "정상적으로 수집되는 글입니다.", "2026년 4월 21일"));
        linkDocumentFetcher.setHtml(thirdPageUrl, crawlableHtml());
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/valid");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(2, response.getNewLinkCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(secondPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(thirdPageUrl));
    }

    @Test
    @DisplayName("시작 페이지 이후 페이지가 다른 URL로 redirect되면 탐색을 중단한다")
    void runStopsWhenNextPageRedirects() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 3);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        String thirdPageUrl = "https://example.com/articles?page=3";
        linkDocumentFetcher.setHtml(firstPageUrl, crawlableHtml());
        linkDocumentFetcher.setHtml(
                secondPageUrl,
                crawlableHtml(
                        "/article/redirected", "Metric Review, 실행을 이끌다", "지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026년 4월 20일"),
                "https://example.com/articles");
        linkDocumentFetcher.setHtml(
                thirdPageUrl,
                crawlableHtml(
                        "/article/ignored", "Metric Review, 실행을 이끌다", "지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026년 4월 20일"));
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getNewLinkCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(secondPageUrl));
        assertEquals(0, linkDocumentFetcher.fetchCount(thirdPageUrl));
    }

    @Test
    @DisplayName("시작 페이지 이후 페이지가 404이면 탐색을 중단한다")
    void runStopsWhenNextPageReturnsNotFound() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 3);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        String thirdPageUrl = "https://example.com/articles?page=3";
        linkDocumentFetcher.setHtml(firstPageUrl, crawlableHtml());
        linkDocumentFetcher.setFailure(secondPageUrl, new HttpStatusException("not found", 404, secondPageUrl));
        linkDocumentFetcher.setHtml(
                thirdPageUrl,
                crawlableHtml(
                        "/article/ignored", "Metric Review, 실행을 이끌다", "지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026년 4월 20일"));
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getNewLinkCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(secondPageUrl));
        assertEquals(0, linkDocumentFetcher.fetchCount(thirdPageUrl));
    }

    @Test
    @DisplayName("시작 페이지를 가져오지 못하면 실행 이력을 FAILED 상태로 기록하고 예외를 전파한다")
    void runRecordsFailedRunAndRethrowsWhenStartPageCannotBeFetched() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        String pageUrl = "https://example.com/articles?page=1";
        ArgumentCaptor<LinkCrawlRun> savedRun = captureSavedRun();
        linkDocumentFetcher.setFailure(pageUrl, new HttpStatusException("not found", 404, pageUrl));
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);

        ApiException exception = assertThrows(ApiException.class, () -> linkBatchRunService.run(batchId));

        assertEquals(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE, exception.getStatus());
        assertEquals(LinkCrawlRunStatus.FAILED, savedRun.getValue().getStatus());
        assertEquals(
                LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE.getCustomStatusCode(),
                savedRun.getValue().getErrorStatusCode());
        assertEquals(exception.getDetail(), savedRun.getValue().getErrorMessage());
        assertNotNull(batch.getLastTriggeredAt());
    }

    @Test
    @DisplayName("시작 페이지 조회 중 일반 예외가 발생해도 ApiException으로 전파하고 실행 이력을 FAILED 상태로 기록한다")
    void runRecordsFailedRunAndRethrowsApiExceptionWhenStartPageFetcherThrowsUnexpectedException() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        String pageUrl = "https://example.com/articles?page=1";
        ArgumentCaptor<LinkCrawlRun> savedRun = captureSavedRun();
        linkDocumentFetcher.setFailure(pageUrl, new IllegalStateException("connection reset"));
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);

        ApiException exception = assertThrows(ApiException.class, () -> linkBatchRunService.run(batchId));

        assertEquals(LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE, exception.getStatus());
        assertEquals(LinkCrawlRunStatus.FAILED, savedRun.getValue().getStatus());
        assertEquals(
                LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE.getCustomStatusCode(),
                savedRun.getValue().getErrorStatusCode());
        assertEquals("connection reset", savedRun.getValue().getErrorMessage());
        assertNotNull(batch.getLastTriggeredAt());
    }

    @Test
    @DisplayName("배치 실행 중 개별 링크 실패를 실행 이력에 기록하고 다음 링크 수집을 계속한다")
    void runRecordsFailedJobUnderRunAndContinuesWhenSingleLinkCannotBeProcessed() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        String pageUrl = "https://example.com/articles?page=1";
        linkDocumentFetcher.setHtml(pageUrl, mixedCrawlHtml());
        linkDocumentFetcher.setHtml("https://example.com/article/missing-date", articleDetailWithoutCreatedAt());
        ArgumentCaptor<LinkCrawlRun> savedRun = captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkCrawlFailedJobRepository).findByBatchIdAndArticleUrl(any(), any());
        doReturn(Collections.emptySet()).when(tagWriteService).resolveTags(any());
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/valid");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getCollectedCount());
        assertEquals(1, response.getNewLinkCount());
        assertEquals(0, response.getExistingLinkCount());
        assertEquals(0, response.getSkippedCount());
        assertEquals(1, response.getFailedJobCount());
        assertEquals(LinkCrawlRunStatus.UNRESOLVED, savedRun.getValue().getStatus());
        assertEquals(1, savedRun.getValue().getFailedJobCount());
        verify(linkRepository, times(1)).save(any());
        UUID savedRunId = Objects.requireNonNull(savedRun.getValue().getId());
        verify(linkCrawlFailedJobRepository, times(1))
                .recordFailure(
                        eq(batchId),
                        eq("https://example.com/article/missing-date"),
                        eq(savedRunId),
                        eq(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED.getCustomStatusCode()),
                        any(),
                        any());
    }

    @Test
    @DisplayName("다른 실행에 연결된 미해소 실패 잡의 URL이 다시 실패하면 그 실행을 이월 상태로 기록한다")
    void runMarksPreviousRunCarriedOverWhenUnresolvedFailedJobFailsAgain() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        UUID previousRunId = UUID.randomUUID();
        givenFailingOnlyRun(batch, previousFailedJob(batch, previousRunId, null));

        linkBatchRunService.run(batchId);

        verify(linkCrawlRunRepository, times(1)).markCarriedOver(previousRunId);
    }

    @Test
    @DisplayName("이미 해소된 실패 잡의 URL이 다시 실패하면 그 잡의 이전 실행 상태는 바꾸지 않는다")
    void runKeepsPreviousRunStatusWhenResolvedFailedJobFailsAgain() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setId(batchId);
        UUID previousRunId = UUID.randomUUID();
        givenFailingOnlyRun(batch, previousFailedJob(batch, previousRunId, Instant.parse("2026-07-02T10:00:00Z")));

        linkBatchRunService.run(batchId);

        verify(linkCrawlRunRepository, never()).markCarriedOver(any());
    }

    @Test
    @DisplayName("한 페이지의 모든 링크가 실패해도 다음 페이지 수집을 계속한다")
    void runContinuesToNextPageWhenEveryLinkOnPageIsRecordedAsFailed() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 2);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        linkDocumentFetcher.setHtml(firstPageUrl, failingOnlyHtml());
        linkDocumentFetcher.setHtml("https://example.com/article/missing-date", articleDetailWithoutCreatedAt());
        linkDocumentFetcher.setHtml(secondPageUrl, crawlableHtml());
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkCrawlFailedJobRepository).findByBatchIdAndArticleUrl(any(), any());
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        // MockK relaxed mock은 스텁하지 않은 이 조회에 null이 아닌 mock을 돌려주어, Kotlin에서는 2페이지의 새 링크가 "이미 연결됨" 경로를 지났다.
        // main은 이 반환값을 null인지만 보므로, MockK가 주던 값을 그대로 적어 같은 흐름을 만든다.
        doReturn(mock(UserLink.class)).when(userLinkRepository).findByUserIdAndLinkId(any(), any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getFailedJobCount());
        assertEquals(1, response.getNewLinkCount());
        verify(linkRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("반복 페이지가 이미 관측한 실패 링크만 포함하면 다음 페이지를 수집하지 않는다")
    void runStopsWhenRepeatedPageContainsOnlyAlreadyFailedLink() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 3);
        batch.setId(batchId);
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        String thirdPageUrl = "https://example.com/articles?page=3";
        linkDocumentFetcher.setHtml(firstPageUrl, failingOnlyHtml());
        linkDocumentFetcher.setHtml(secondPageUrl, failingOnlyHtml());
        linkDocumentFetcher.setHtml(thirdPageUrl, crawlableHtml());
        linkDocumentFetcher.setHtml("https://example.com/article/missing-date", articleDetailWithoutCreatedAt());
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(null).when(linkCrawlFailedJobRepository).findByBatchIdAndArticleUrl(any(), any());
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        doReturn(null).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(0, response.getNewLinkCount());
        assertEquals(1, response.getFailedJobCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(1, linkDocumentFetcher.fetchCount(secondPageUrl));
        assertEquals(0, linkDocumentFetcher.fetchCount(thirdPageUrl));
        verify(linkRepository, never()).save(any());
    }

    @Test
    @DisplayName("페이지가 이미 연결된 기존 링크만 포함하면 다음 페이지를 수집하지 않는다")
    void runStopsWhenPageContainsOnlyAlreadyConnectedExistingLink() {
        UUID batchId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date", 2);
        batch.setId(batchId);
        Link existingLink = Link.builder()
                .title("Metric Review, 실행을 이끌다")
                .url("https://example.com/article/metric-review")
                .summary("기존 링크입니다.")
                .build();
        existingLink.setId(UUID.randomUUID());
        String firstPageUrl = "https://example.com/articles?page=1";
        String secondPageUrl = "https://example.com/articles?page=2";
        linkDocumentFetcher.setHtml(firstPageUrl, crawlableHtml());
        linkDocumentFetcher.setHtml(
                secondPageUrl, crawlableHtml("/article/valid", "정상 수집 글", "정상적으로 수집되는 글입니다.", "2026년 4월 21일"));
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(batchId);
        doReturn(existingLink).when(linkRepository).findByUrl("https://example.com/article/metric-review");
        doReturn(null).when(linkRepository).findByUrl("https://example.com/article/valid");
        doAnswer(invocation -> {
                    Link link = invocation.getArgument(0);
                    link.setId(UUID.randomUUID());
                    return link;
                })
                .when(linkRepository)
                .save(any());
        // MockK relaxed mock은 맞는 스텁이 없는 호출에 null이 아닌 mock을 돌려주었다. 위 save 스텁이 existingLink의 id를 바꾸므로
        // 아래 두 스텁 모두 실제 호출과 맞지 않고, Kotlin에서는 이 relaxed 응답(이미 연결됨) 덕분에 수집이 첫 페이지에서 멈췄다.
        // Mockito mock은 같은 자리에서 null을 돌려주므로, MockK가 주던 값을 가장 먼저 건 포괄 스텁으로 적어 같은 흐름을 만든다.
        doReturn(mock(UserLink.class)).when(userLinkRepository).findByUserIdAndLinkId(any(), any());
        doReturn(UserLink.builder()
                        .user(batch.getCompanyUser())
                        .link(existingLink)
                        .build())
                .when(userLinkRepository)
                .findByUserIdAndLinkId(
                        Objects.requireNonNull(batch.getCompanyUser().getId()),
                        Objects.requireNonNull(existingLink.getId()));
        doReturn(null)
                .when(userLinkRepository)
                .findByUserIdAndLinkId(
                        eq(Objects.requireNonNull(batch.getCompanyUser().getId())),
                        argThat(linkId -> !Objects.equals(linkId, existingLink.getId())));
        doAnswer(invocation -> invocation.<UserLink>getArgument(0))
                .when(userLinkRepository)
                .save(any());

        LinkBatchRunResponse response = linkBatchRunService.run(batchId);

        assertEquals(1, response.getCollectedCount());
        assertEquals(0, response.getNewLinkCount());
        assertEquals(1, response.getExistingLinkCount());
        assertEquals(1, linkDocumentFetcher.fetchCount(firstPageUrl));
        assertEquals(0, linkDocumentFetcher.fetchCount(secondPageUrl));
        verify(linkRepository, times(1)).save(existingLink);
        verify(linkRepository, never()).save(argThat(link -> link != existingLink));
    }

    @Test
    @DisplayName("자동 재시도는 활성 배치, 백오프, 최대 실패 횟수, 배치 크기 조건으로 대상만 조회한다")
    void retryAllUnresolvedFailedJobsLimitsAutomaticRetryCandidates() {
        Instant now = Instant.parse("2026-07-02T10:00:00Z");
        Instant retryableBefore = now.minus(Duration.ofMinutes(30));
        PageRequest pageable = PageRequest.of(0, 50);
        doReturn(Collections.emptyList())
                .when(linkCrawlFailedJobRepository)
                .findRetryableAutomaticJobs(3, retryableBefore, pageable);

        linkBatchRunService.retryAllUnresolvedFailedJobs(now);

        verify(linkCrawlFailedJobRepository, times(1)).findRetryableAutomaticJobs(3, retryableBefore, pageable);
    }

    @Test
    @DisplayName("수동 재시도도 배치 크기 조건으로 미해소 실패 잡을 조회한다")
    void retryRunFailedJobsLimitsManualRetryCandidates() {
        UUID runId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        LinkCrawlRun run = LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.MANUAL)
                .status(LinkCrawlRunStatus.UNRESOLVED)
                .failedJobCount(1)
                .startedAt(Instant.parse("2026-07-02T10:00:00Z"))
                .finishedAt(Instant.parse("2026-07-02T10:00:00Z"))
                .build();
        run.setId(runId);
        PageRequest pageable = PageRequest.of(0, 50);
        doReturn(true).when(linkCrawlRunRepository).existsById(runId);
        doReturn(Optional.of(run)).when(linkCrawlRunRepository).findById(runId);
        doReturn(Collections.emptyList())
                .when(linkCrawlFailedJobRepository)
                .findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(runId, pageable);
        doReturn(0L).when(linkCrawlFailedJobRepository).countByLastRunIdAndResolvedAtIsNull(runId);

        LinkCrawlFailedJobRetryResponse response = linkBatchRunService.retryRunFailedJobs(runId);

        assertEquals(0, response.getRetriedCount());
        assertEquals(0, response.getResolvedCount());
        assertEquals(0, response.getStillUnresolvedCount());
        assertEquals(LinkCrawlRunStatus.RESOLVED, response.getRunStatus());
        verify(linkCrawlFailedJobRepository, times(1))
                .findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(runId, pageable);
    }

    @Test
    @DisplayName("자동 재시도 대상 조회 후 비활성화된 배치의 실패 잡은 재시도하지 않는다")
    void retryAllUnresolvedFailedJobsSkipsJobWhenBatchBecomesInactive() {
        Instant now = Instant.parse("2026-07-02T10:00:00Z");
        LinkCrawlBatch batch = createBatch(".created-date");
        batch.setActive(false);
        LinkCrawlRun run = LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.MANUAL)
                .status(LinkCrawlRunStatus.UNRESOLVED)
                .failedJobCount(1)
                .startedAt(now.minus(Duration.ofHours(1)))
                .finishedAt(now.minus(Duration.ofHours(1)))
                .build();
        run.setId(UUID.randomUUID());
        LinkCrawlFailedJob failedJob = LinkCrawlFailedJob.builder()
                .batch(batch)
                .lastRun(run)
                .articleUrl("https://example.com/article/retry")
                .errorStatusCode(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED.getCustomStatusCode())
                .errorMessage("생성일 없음")
                .failureCount(1)
                .lastFailedAt(now.minus(Duration.ofHours(1)))
                .build();
        failedJob.setId(UUID.randomUUID());
        doReturn(List.of(failedJob))
                .when(linkCrawlFailedJobRepository)
                .findRetryableAutomaticJobs(anyInt(), any(), any());
        doReturn(Optional.of(failedJob))
                .when(linkCrawlFailedJobRepository)
                .findById(Objects.requireNonNull(failedJob.getId()));

        linkBatchRunService.retryAllUnresolvedFailedJobs(now);

        verify(linkRepository, never()).findByUrl(any());
        verify(linkCrawlFailedJobRepository, never()).recordRetryFailureIfUnresolved(any(), anyInt(), any(), any());
        verify(linkCrawlFailedJobRepository, never()).markResolvedIfUnresolved(any(), any(), any());
    }

    @Test
    @DisplayName("수동 재시도 대상 조회 후 다른 경로가 해소한 실패 잡은 상세 페이지를 조회하지 않는다")
    void retryRunFailedJobsSkipsFetchWhenJobResolvedAfterCandidateLookup() {
        Instant now = Instant.parse("2026-07-02T10:00:00Z");
        UUID runId = UUID.randomUUID();
        LinkCrawlBatch batch = createBatch(".created-date");
        LinkCrawlRun run = LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.MANUAL)
                .status(LinkCrawlRunStatus.UNRESOLVED)
                .failedJobCount(1)
                .startedAt(now.minus(Duration.ofHours(1)))
                .finishedAt(now.minus(Duration.ofHours(1)))
                .build();
        run.setId(runId);
        String articleUrl = "https://example.com/article/resolved-elsewhere";
        // 후보 목록을 뽑은 뒤 정기 수집이나 수동 등록이 같은 URL을 먼저 해소한 상태를 나타낸다.
        LinkCrawlFailedJob resolvedJob = LinkCrawlFailedJob.builder()
                .batch(batch)
                .lastRun(run)
                .articleUrl(articleUrl)
                .errorStatusCode(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED.getCustomStatusCode())
                .errorMessage("생성일 없음")
                .failureCount(1)
                .resolvedAt(now)
                .lastFailedAt(now.minus(Duration.ofHours(1)))
                .build();
        resolvedJob.setId(UUID.randomUUID());
        PageRequest pageable = PageRequest.of(0, 50);
        doReturn(true).when(linkCrawlRunRepository).existsById(runId);
        doReturn(Optional.of(run)).when(linkCrawlRunRepository).findById(runId);
        doReturn(List.of(resolvedJob))
                .when(linkCrawlFailedJobRepository)
                .findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(runId, pageable);
        doReturn(Optional.of(resolvedJob))
                .when(linkCrawlFailedJobRepository)
                .findById(Objects.requireNonNull(resolvedJob.getId()));
        doReturn(0L).when(linkCrawlFailedJobRepository).countByLastRunIdAndResolvedAtIsNull(runId);

        LinkCrawlFailedJobRetryResponse response = linkBatchRunService.retryRunFailedJobs(runId);

        assertEquals(0, linkDocumentFetcher.fetchCount(articleUrl));
        assertEquals(1, response.getRetriedCount());
        assertEquals(0, response.getResolvedCount());
        assertEquals(0, response.getStillUnresolvedCount());
        verify(linkCrawlFailedJobRepository, never()).recordRetryFailureIfUnresolved(any(), anyInt(), any(), any());
        verify(linkCrawlFailedJobRepository, never()).markResolvedIfUnresolved(any(), any(), any());
    }

    private void givenFailingOnlyRun(LinkCrawlBatch batch, LinkCrawlFailedJob existingFailedJob) {
        linkDocumentFetcher.setHtml("https://example.com/articles?page=1", failingOnlyHtml());
        linkDocumentFetcher.setHtml("https://example.com/article/missing-date", articleDetailWithoutCreatedAt());
        captureSavedRun();
        doReturn(Optional.of(batch)).when(linkCrawlBatchRepository).findById(Objects.requireNonNull(batch.getId()));
        doReturn(existingFailedJob)
                .when(linkCrawlFailedJobRepository)
                .findByBatchIdAndArticleUrl(
                        Objects.requireNonNull(batch.getId()), "https://example.com/article/missing-date");
    }

    private LinkCrawlFailedJob previousFailedJob(LinkCrawlBatch batch, UUID previousRunId, Instant resolvedAt) {
        LinkCrawlRun previousRun = LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.SCHEDULED)
                .status(LinkCrawlRunStatus.UNRESOLVED)
                .failedJobCount(1)
                .startedAt(Instant.parse("2026-07-01T10:00:00Z"))
                .finishedAt(Instant.parse("2026-07-01T10:00:00Z"))
                .build();
        previousRun.setId(previousRunId);
        LinkCrawlFailedJob failedJob = LinkCrawlFailedJob.builder()
                .batch(batch)
                .lastRun(previousRun)
                .articleUrl("https://example.com/article/missing-date")
                .errorStatusCode(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED.getCustomStatusCode())
                .errorMessage("생성일 없음")
                .resolvedAt(resolvedAt)
                .build();
        failedJob.setId(UUID.randomUUID());
        return failedJob;
    }

    private LinkCrawlBatch createBatch(String createdAtSelectors) {
        return createBatch(createdAtSelectors, 1);
    }

    private LinkCrawlBatch createBatch(String createdAtSelectors, int endPage) {
        User companyUser = User.builder()
                .name("토스")
                .email("company@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/company.png")
                .build();
        companyUser.setId(UUID.randomUUID());
        return LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("토스 링크 수집")
                .baseUrl("https://example.com")
                .pageUriTemplate("/articles?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors(createdAtSelectors)
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .endPage(endPage)
                .active(true)
                .tagNames("engineering")
                .build();
    }

    private String crawlableHtml() {
        return crawlableHtml(
                "/article/metric-review", "Metric Review, 실행을 이끌다", "지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026년 4월 20일");
    }

    private String crawlableHtml(String articlePath, String title, String summary, String createdAtText) {
        return "<html>\n"
                + "  <body>\n"
                + "    <div class=\"article-card\">\n"
                + "      <a class=\"article-link\" href=\"" + articlePath + "\">\n"
                + "        <div class=\"title\">" + title + "</div>\n"
                + "        <div class=\"summary\">" + summary + "</div>\n"
                + "        <div class=\"created-date\">" + createdAtText + "</div>\n"
                + "      </a>\n"
                + "    </div>\n"
                + "  </body>\n"
                + "</html>";
    }

    private String mixedCrawlHtml() {
        return """
                <html>
                  <body>
                    <div class="article-card">
                      <a class="article-link" href="/article/missing-date">
                        <div class="title">생성일 없는 글</div>
                        <div class="summary">생성일 selector가 맞지 않는 글입니다.</div>
                      </a>
                    </div>
                    <div class="article-card">
                      <a class="article-link" href="/article/valid">
                        <div class="title">정상 수집 글</div>
                        <div class="summary">정상적으로 수집되는 글입니다.</div>
                        <div class="created-date">2026년 4월 21일</div>
                      </a>
                    </div>
                  </body>
                </html>""";
    }

    private String failingOnlyHtml() {
        return """
                <html>
                  <body>
                    <div class="article-card">
                      <a class="article-link" href="/article/missing-date">
                        <div class="title">생성일 없는 글</div>
                        <div class="summary">생성일 selector가 맞지 않는 글입니다.</div>
                      </a>
                    </div>
                  </body>
                </html>""";
    }

    private String articleDetailWithoutCreatedAt() {
        return """
                <html>
                  <body>
                    <h1>생성일 없는 글</h1>
                  </body>
                </html>""";
    }

    private String listHtmlWithoutCreatedAt() {
        return """
                <html>
                  <body>
                    <div class="article-card">
                      <a class="article-link" href="/article/metric-review">
                        <div class="title">Metric Review, 실행을 이끌다</div>
                        <div class="summary">지표 리뷰로 실행 리듬을 만든 이야기입니다.</div>
                      </a>
                    </div>
                  </body>
                </html>""";
    }

    private String articleDetailHtml() {
        return articleDetailHtml("2026년 4월 20일");
    }

    private String articleDetailHtml(String createdAtText) {
        return "<html>\n"
                + "  <body>\n"
                + "    <h1>Metric Review, 실행을 이끌다</h1>\n"
                + "    <div class=\"created-date\">" + createdAtText + "</div>\n"
                + "  </body>\n"
                + "</html>";
    }

    private static class StubLinkDocumentFetcher implements LinkDocumentFetcher {
        String html = "";
        private final Map<String, StubPage> htmlByUrl = new LinkedHashMap<>();
        private final Map<String, Throwable> failureByUrl = new LinkedHashMap<>();
        private final Map<String, Integer> fetchCounts = new LinkedHashMap<>();

        void setHtml(String url, String value) {
            setHtml(url, value, url);
        }

        void setHtml(String url, String value, String location) {
            htmlByUrl.put(url, new StubPage(value, location));
        }

        void setFailure(String url, Throwable throwable) {
            failureByUrl.put(url, throwable);
        }

        int fetchCount(String url) {
            Integer fetchCount = fetchCounts.get(url);
            return fetchCount == null ? 0 : fetchCount;
        }

        @Override
        public Document fetch(String url) {
            fetchCounts.put(url, fetchCount(url) + 1);
            Throwable failure = failureByUrl.get(url);
            if (failure != null) {
                throw throwUnchecked(failure);
            }
            StubPage registeredPage = htmlByUrl.get(url);
            StubPage stubPage = registeredPage == null ? new StubPage(html, url) : registeredPage;
            return Jsoup.parse(stubPage.html(), stubPage.location());
        }

        // fetch는 checked 예외를 선언하지 않지만, Kotlin 원본처럼 HttpStatusException(checked)도 감싸지 않고 그대로 던져야
        // main이 예외 타입으로 가르는 분기가 같아진다. 그래서 컴파일러의 checked 예외 검사만 피해 원래 예외를 던진다.
        @SuppressWarnings("unchecked")
        private static <E extends Throwable> RuntimeException throwUnchecked(Throwable throwable) throws E {
            throw (E) throwable;
        }

        private record StubPage(String html, String location) {}
    }

    private static class ImmediateTransactionOperations implements TransactionOperations {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(new SimpleTransactionStatus());
        }
    }
}
