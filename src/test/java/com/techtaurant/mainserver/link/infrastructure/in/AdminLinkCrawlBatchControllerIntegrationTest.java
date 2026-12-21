package com.techtaurant.mainserver.link.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.response.ValidatableResponse;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("AdminLinkCrawlBatchController 통합 테스트")
class AdminLinkCrawlBatchControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private LinkCrawlBatchRepository linkCrawlBatchRepository;

    @Autowired
    private LinkCrawlRunRepository linkCrawlRunRepository;

    @Autowired
    private LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User adminUser;
    private User companyUser;
    private String adminAccessToken;
    private HttpServer httpServer;
    private String crawlerBaseUrl;
    private final ConcurrentHashMap<Integer, AtomicInteger> pageRequestCounts = new ConcurrentHashMap<>();

    @BeforeEach
    void setUpTestData() throws Exception {
        userRepository.deleteAllInBatch();
        pageRequestCounts.clear();

        adminUser = userRepository.save(User.builder()
                .name("관리자")
                .email("admin-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("admin-id-" + UUID.randomUUID())
                .role(UserRole.ADMIN)
                .profileImageUrl("https://example.com/admin-profile.jpg")
                .build());

        companyUser = userRepository.save(User.builder()
                .name("토스")
                .email("contact@toss.im")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-toss")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());

        adminAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(adminUser.getId()), adminUser.getRole());

        httpServer = HttpServer.create(new InetSocketAddress(0), 0);
        httpServer.createContext("/category/engineering", exchange -> {
            int page = resolvePage(exchange.getRequestURI().getQuery());
            pageRequestCounts.computeIfAbsent(page, key -> new AtomicInteger()).incrementAndGet();

            String html =
                    switch (page) {
                        case 1 -> """
                                <html>
                                  <body>
                                    <div class="article-card">
                                      <a class="article-link" href="/article/metric-review">
                                        <div class="title">Metric Review, 실행을 이끌다</div>
                                        <div class="summary">인사이트는 있는데 실행이 느릴 때, 지표 리뷰로 실행 리듬을 만든 이야기입니다.</div>
                                        <div class="author">박종익</div>
                                        <div class="published-date o6bzluc">2026년 4월 20일</div>
                                      </a>
                                    </div>
                                    <div class="article-card">
                                      <a class="article-link" href="/article/starrocks">
                                        <div class="title">StarRocks 운영기</div>
                                        <div class="summary">서비스 쿼리가 밀리기 시작했을 때 우리가 선택한 멀티테넌트 격리 전략을 정리했습니다.</div>
                                        <div class="author">이유진</div>
                                        <div class="published-date o6bzluc">2026년 4월 19일</div>
                                      </a>
                                    </div>
                                  </body>
                                </html>""";
                        case 2 -> """
                                <html>
                                  <body>
                                    <div class="article-card">
                                      <a class="article-link" href="/article/cache-layer">
                                        <div class="title">Cache Layer 개선기</div>
                                        <div class="summary">반복 조회 부하를 낮추기 위해 캐시 계층을 재설계한 경험을 정리했습니다.</div>
                                        <div class="author">김도현</div>
                                        <div class="published-date o6bzluc">2026년 4월 18일</div>
                                      </a>
                                    </div>
                                  </body>
                                </html>""";
                        case 99 -> longTitlePageHtml();
                        default -> null;
                    };

            if (html == null) {
                exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.value(), -1);
                exchange.close();
                return;
            }

            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(HttpStatus.OK.value(), bytes.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(bytes);
            }
        });
        httpServer.createContext("/article", exchange -> {
            String requestPath = exchange.getRequestURI().getPath();
            String html;
            if ("/article/metric-review".equals(requestPath)) {
                html = articleDetailHtml(
                        "Metric Review, 실행을 이끌다", "인사이트는 있는데 실행이 느릴 때, 지표 리뷰로 실행 리듬을 만든 이야기입니다.", "2026년 4월 20일");
            } else if ("/article/starrocks".equals(requestPath)) {
                html = articleDetailHtml(
                        "StarRocks 운영기", "서비스 쿼리가 밀리기 시작했을 때 우리가 선택한 멀티테넌트 격리 전략을 정리했습니다.", "2026년 4월 19일");
            } else if ("/article/cache-layer".equals(requestPath)) {
                html = articleDetailHtml("Cache Layer 개선기", "반복 조회 부하를 낮추기 위해 캐시 계층을 재설계한 경험을 정리했습니다.", "2026년 4월 18일");
            } else {
                html = null;
            }

            if (html == null) {
                exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.value(), -1);
                exchange.close();
                return;
            }

            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(HttpStatus.OK.value(), bytes.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(bytes);
            }
        });
        httpServer.start();

        crawlerBaseUrl = "http://localhost:" + httpServer.getAddress().getPort();
    }

    @AfterEach
    void tearDownServer() {
        httpServer.stop(0);
    }

    @Test
    @DisplayName("관리자는 회사 배치를 등록하고 수동 실행으로 링크를 수집할 수 있다")
    void adminCanCreateBatchAndRunManually() {
        String batchId = given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "토스 엔지니어링 링크 수집",
                          "baseUrl": "%s",
                          "pageUriTemplate": "/category/engineering?page={page}",
                          "itemSelector": ".article-card",
                          "articleLinkSelector": "a.article-link",
                          "titleSelector": ".title",
                          "summarySelector": ".summary",
                          "createdAtSelectors": ["div.o6bzluc"],
                          "tagNames": ["engineering", "backend"],
                          "cronExpression": "0 0 * * * *",
                          "startPage": 1,
                          "endPage": 2,
                          "active": true
                        }"""
                                .formatted(crawlerBaseUrl))
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/link-crawl-batches")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.name", equalTo("토스 엔지니어링 링크 수집"))
                .body("data.endPage", equalTo(2))
                .body("data", not(hasKey("canCrawl")))
                .body("data.tagNames", hasSize(2))
                .extract()
                .path("data.id");
        assertEquals(2, pageRequestCount(1));
        assertEquals(1, pageRequestCount(2));
        assertEquals(3, linkRepository.findAll().size());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batchId + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.collectedCount", equalTo(2))
                .body("data.newLinkCount", equalTo(0))
                .body("data.existingLinkCount", equalTo(2))
                .body("data.skippedCount", equalTo(0));

        List<Link> savedLinks = linkRepository.findAllWithTags();
        assertEquals(3, savedLinks.size());
        assertEquals(
                3,
                userLinkRepository
                        .findByUserIdAndLinkIdIn(
                                Objects.requireNonNull(companyUser.getId()),
                                savedLinks.stream()
                                        .map(savedLink -> Objects.requireNonNull(savedLink.getId()))
                                        .toList())
                        .size());
        assertTrue(savedLinks.stream().allMatch(savedLink -> savedLink.getTags().stream()
                .map(Tag::getName)
                .toList()
                .containsAll(List.of("engineering", "backend"))));
        assertEquals(
                "2026-04-20T00:00:00Z",
                savedLinks.stream()
                        .filter(savedLink -> savedLink.getUrl().endsWith("/article/metric-review"))
                        .findFirst()
                        .orElseThrow()
                        .getCreatedAt()
                        .toString());

        LinkCrawlBatch savedBatch =
                linkCrawlBatchRepository.findById(UUID.fromString(batchId)).orElseThrow();
        savedBatch.setTagNames("new-tag");
        linkCrawlBatchRepository.saveAndFlush(savedBatch);

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batchId + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.collectedCount", equalTo(2))
                .body("data.newLinkCount", equalTo(0))
                .body("data.existingLinkCount", equalTo(2));

        assertEquals(4, pageRequestCount(1));
        assertEquals(1, pageRequestCount(2));
        assertTrue(linkRepository.findAllWithTags().stream().allMatch(link -> link.getTags().stream()
                .noneMatch(tag -> tag.getName().equals("new-tag"))));
        assertEquals(null, tagRepository.findByName("new-tag"));
    }

    @Test
    @DisplayName("수집 링크 필드가 DB 길이를 초과해도 정상 링크와 실패 잡을 함께 기록한다")
    void runRecordsFailedJobAndKeepsValidLinksWhenCrawledFieldsExceedDatabaseLimits() {
        LinkCrawlBatch batch = linkCrawlBatchRepository.save(LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("긴 제목 실패 기록 배치")
                .baseUrl(crawlerBaseUrl)
                .pageUriTemplate("/category/engineering?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors("div.o6bzluc")
                .cronExpression("0 0 * * * *")
                .startPage(99)
                .active(true)
                .tagNames("engineering")
                .build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.collectedCount", equalTo(1))
                .body("data.newLinkCount", equalTo(1))
                .body("data.failedJobCount", equalTo(2));

        List<Link> savedLinks = linkRepository.findAll();
        assertEquals(1, savedLinks.size());
        assertEquals(
                crawlerBaseUrl + "/article/valid-after-long-title",
                singleElement(savedLinks).getUrl());

        LinkCrawlRun savedRun = singleElement(
                linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(Objects.requireNonNull(batch.getId())));
        List<LinkCrawlFailedJob> failedJobs =
                linkCrawlFailedJobRepository.findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(
                        Objects.requireNonNull(savedRun.getId()));
        assertEquals(2, failedJobs.size());
        assertTrue(failedJobs.stream()
                .anyMatch(failedJob -> failedJob.getArticleUrl().equals(crawlerBaseUrl + "/article/too-long-title")));
        assertTrue(failedJobs.stream()
                .anyMatch(failedJob -> failedJob.getArticleUrl().length() == 2048));
    }

    @Test
    @DisplayName("마지막 페이지가 시작 페이지보다 작으면 배치 등록 요청 검증이 실패한다")
    void createBatchFailsValidationWhenEndPageIsBeforeStartPage() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "페이지 범위 오류 배치",
                          "baseUrl": "%s",
                          "pageUriTemplate": "/category/engineering?page={page}",
                          "itemSelector": ".article-card",
                          "articleLinkSelector": "a.article-link",
                          "titleSelector": ".title",
                          "summarySelector": ".summary",
                          "createdAtSelectors": [".created-date"],
                          "tagNames": ["engineering"],
                          "cronExpression": "0 0 * * * *",
                          "startPage": 3,
                          "endPage": 2,
                          "active": true
                        }"""
                                .formatted(crawlerBaseUrl))
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/link-crawl-batches")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(400))
                .body("data.errors.pageRangeValid", equalTo("endPage는 startPage보다 작을 수 없습니다"));

        assertTrue(linkCrawlBatchRepository.findAll().isEmpty());
    }

    @Test
    @DisplayName("첫 페이지에서 링크를 하나도 수집할 수 없으면 배치 등록이 실패한다")
    void createBatchFailsWhenFirstPageHasNoCrawlableLink() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "수집 불가 배치",
                          "baseUrl": "%s",
                          "pageUriTemplate": "/category/engineering?page={page}",
                          "itemSelector": ".missing-article-card",
                          "articleLinkSelector": "a.article-link",
                          "titleSelector": ".title",
                          "summarySelector": ".summary",
                          "createdAtSelectors": ["div.o6bzluc"],
                          "tagNames": ["engineering"],
                          "cronExpression": "0 0 * * * *",
                          "startPage": 1,
                          "endPage": 2,
                          "active": true
                        }"""
                                .formatted(crawlerBaseUrl))
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/link-crawl-batches")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(6007));

        assertEquals(1, pageRequestCount(1));
        assertTrue(linkCrawlBatchRepository.findAll().isEmpty());
    }

    @Test
    @DisplayName("배치 등록 시 생성일을 수집할 수 없으면 등록이 실패한다")
    void createBatchFailsWhenCreatedAtCannotBeCollected() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "날짜 selector 오류 배치",
                          "baseUrl": "%s",
                          "pageUriTemplate": "/category/engineering?page={page}",
                          "itemSelector": ".article-card",
                          "articleLinkSelector": "a.article-link",
                          "titleSelector": ".title",
                          "summarySelector": ".summary",
                          "createdAtSelectors": [".missing-date"],
                          "tagNames": ["engineering"],
                          "cronExpression": "0 0 * * * *",
                          "startPage": 1,
                          "active": true
                        }"""
                                .formatted(crawlerBaseUrl))
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/link-crawl-batches")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(6006));

        assertEquals(1, pageRequestCount(1));
        assertTrue(linkCrawlBatchRepository.findAll().isEmpty());
    }

    @Test
    @DisplayName("관리자는 실행 이력을 조회하고 미해소 실패 잡을 재시도해 모두 해소되면 RESOLVED 상태가 된다")
    void adminCanReviewRunsAndRetryUnresolvedFailedJobsUntilResolved() {
        LinkCrawlBatch batch = linkCrawlBatchRepository.save(LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("날짜 selector 오류 배치")
                .baseUrl(crawlerBaseUrl)
                .pageUriTemplate("/category/engineering?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors(".missing-date")
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .endPage(2)
                .active(true)
                .tagNames("engineering")
                .build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.collectedCount", equalTo(0))
                .body("data.newLinkCount", equalTo(0))
                .body("data.failedJobCount", equalTo(3));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(1))
                .body("data[0].batchId", equalTo(String.valueOf(batch.getId())))
                .body("data[0].triggerType", equalTo("MANUAL"))
                .body("data[0].status", equalTo("UNRESOLVED"))
                .body("data[0].failedJobCount", equalTo(3))
                .body("data[0].hasUnresolvedFailedJobs", equalTo(true));

        UUID runId = Objects.requireNonNull(singleElement(linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(
                        Objects.requireNonNull(batch.getId())))
                .getId());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-runs/" + runId + "/failed-jobs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(3))
                .body("data[0].lastRunId", equalTo(runId.toString()))
                .body("data[0].batchId", equalTo(String.valueOf(batch.getId())))
                .body("data[0]", not(hasKey("resolved")))
                .body("data[0].resolvedAt", equalTo(null))
                .body("data[0].failureCount", equalTo(1))
                .body("data[0].errorStatusCode", equalTo(6006));

        batch.setCreatedAtSelectors("div.o6bzluc");
        linkCrawlBatchRepository.saveAndFlush(batch);

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-runs/" + runId + "/failed-job-retries")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.retriedCount", equalTo(3))
                .body("data.resolvedCount", equalTo(3))
                .body("data.stillUnresolvedCount", equalTo(0))
                .body("data.runStatus", equalTo("RESOLVED"));

        assertEquals(3, linkRepository.findAll().size());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-runs/" + runId + "/failed-jobs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(0));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(1))
                .body("data[0].status", equalTo("RESOLVED"))
                .body("data[0].hasUnresolvedFailedJobs", equalTo(false));
    }

    @Test
    @DisplayName("기존 URL이 새 회사에 연결되면 다음 페이지까지 수집한다")
    void runBatchContinuesWhenExistingLinksAreNewlyConnectedToCompany() {
        User anotherCompany = userRepository.save(User.builder()
                .name("다른 회사")
                .email("another-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-another-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/another.png")
                .build());
        List<Link> existingLinks = List.of(
                saveExistingLinkForSource(anotherCompany, "/article/metric-review", "Metric Review, 실행을 이끌다"),
                saveExistingLinkForSource(anotherCompany, "/article/starrocks", "StarRocks 운영기"),
                saveExistingLinkForSource(anotherCompany, "/article/cache-layer", "Cache Layer 개선기"));

        LinkCrawlBatch batch = linkCrawlBatchRepository.save(LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("토스 기존 링크 연결 배치")
                .baseUrl(crawlerBaseUrl)
                .pageUriTemplate("/category/engineering?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors("div.o6bzluc")
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .endPage(2)
                .active(true)
                .tagNames("engineering")
                .build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.collectedCount", equalTo(3))
                .body("data.newLinkCount", equalTo(0))
                .body("data.existingLinkCount", equalTo(3))
                .body("data.skippedCount", equalTo(0));

        List<UUID> existingLinkIds = existingLinks.stream()
                .map(existingLink -> Objects.requireNonNull(existingLink.getId()))
                .toList();
        assertEquals(1, pageRequestCount(1));
        assertEquals(1, pageRequestCount(2));
        assertEquals(
                3,
                userLinkRepository
                        .findByUserIdAndLinkIdIn(Objects.requireNonNull(companyUser.getId()), existingLinkIds)
                        .size());
        assertEquals(
                3,
                userLinkRepository
                        .findByUserIdAndLinkIdIn(Objects.requireNonNull(anotherCompany.getId()), existingLinkIds)
                        .size());
    }

    @Test
    @DisplayName("같은 URL이 여러 실행에서 실패하면 배치 실패 잡은 한 건으로 누적되고 이전 실행은 이월되며, 이후 수집에 성공하면 마지막 실패 실행이 해소된다")
    void batchFailedJobsAccumulateAcrossRunsAndResolveOnSuccessfulCrawl() {
        LinkCrawlBatch batch = saveFailingDateSelectorBatch();

        for (int runIndex = 0; runIndex < 2; runIndex++) {
            given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                    .when()
                    .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                    .then()
                    .statusCode(HttpStatus.OK.value())
                    .body("data.failedJobCount", equalTo(3));
        }

        List<UUID> runIds =
                linkCrawlRunRepository
                        .findAllByBatchIdOrderByStartedAtDesc(Objects.requireNonNull(batch.getId()))
                        .stream()
                        .map(run -> Objects.requireNonNull(run.getId()))
                        .toList();
        UUID secondRunId = runIds.get(0);
        UUID firstRunId = runIds.get(1);
        assertRunStatuses(
                batch,
                List.of(
                        new ExpectedRunStatus(secondRunId, "UNRESOLVED"),
                        new ExpectedRunStatus(firstRunId, "CARRIED_OVER")));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-runs/" + firstRunId + "/failed-job-retries")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.retriedCount", equalTo(0))
                .body("data.runStatus", equalTo("CARRIED_OVER"));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/failed-jobs?resolved=false")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(3))
                .body("data[0].failureCount", equalTo(2))
                .body("data[0].batchId", equalTo(String.valueOf(batch.getId())));

        batch.setCreatedAtSelectors("div.o6bzluc");
        linkCrawlBatchRepository.saveAndFlush(batch);

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.failedJobCount", equalTo(0));

        UUID thirdRunId = Objects.requireNonNull(linkCrawlRunRepository
                .findAllByBatchIdOrderByStartedAtDesc(Objects.requireNonNull(batch.getId()))
                .iterator()
                .next()
                .getId());
        assertRunStatuses(
                batch,
                List.of(
                        new ExpectedRunStatus(thirdRunId, "COMPLETED"),
                        new ExpectedRunStatus(secondRunId, "RESOLVED"),
                        new ExpectedRunStatus(firstRunId, "CARRIED_OVER")));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/failed-jobs?resolved=false")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(0));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/failed-jobs?resolved=true")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(3));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/failed-jobs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(3));
    }

    @Test
    @DisplayName("실패 잡에 링크를 직접 등록하면 그 URL로 배치 태그가 붙은 링크가 회사 소유로 등록되고 실패 잡이 해소된다")
    void registeringFailedJobLinkCreatesCompanyOwnedLinkAndResolvesFailedJob() {
        LinkCrawlBatch batch = saveFailingDateSelectorBatch();
        runBatchExpectingFailedJobs(batch, 3);
        String failedArticleUrl = crawlerBaseUrl + "/article/metric-review";
        LinkCrawlFailedJob failedJob = Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                Objects.requireNonNull(batch.getId()), failedArticleUrl));

        registerFailedJobLink(Objects.requireNonNull(failedJob.getId()), "관리자가 직접 입력한 제목")
                .statusCode(HttpStatus.CREATED.value());

        Link linkFoundByUrl = Objects.requireNonNull(linkRepository.findByUrl(failedArticleUrl));
        Link registeredLink =
                Objects.requireNonNull(linkRepository.findByIdWithTags(Objects.requireNonNull(linkFoundByUrl.getId())));
        assertEquals("관리자가 직접 입력한 제목", registeredLink.getTitle());
        assertEquals("관리자가 직접 입력한 요약", registeredLink.getSummary());
        assertEquals(Instant.parse("2026-04-20T00:00:00Z"), registeredLink.getCreatedAt());
        assertEquals(
                List.of("engineering"),
                registeredLink.getTags().stream().map(Tag::getName).toList());
        assertEquals(
                1,
                userLinkRepository
                        .findByUserIdAndLinkIdIn(
                                Objects.requireNonNull(companyUser.getId()),
                                List.of(Objects.requireNonNull(registeredLink.getId())))
                        .size());
        assertEquals(
                0,
                userLinkRepository
                        .findByUserIdAndLinkIdIn(
                                Objects.requireNonNull(adminUser.getId()),
                                List.of(Objects.requireNonNull(registeredLink.getId())))
                        .size());
        assertNotNull(linkCrawlFailedJobRepository
                .findById(Objects.requireNonNull(failedJob.getId()))
                .get()
                .getResolvedAt());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/failed-jobs?resolved=false")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(2))
                .body("data.articleUrl", not(hasItem(failedArticleUrl)));
    }

    @Test
    @DisplayName("실행의 마지막 미해소 실패 잡까지 링크를 직접 등록하면 실행 이력 상태가 RESOLVED로 전환된다")
    void registeringLinkForLastUnresolvedFailedJobMarksRunResolved() {
        LinkCrawlBatch batch = saveFailingDateSelectorBatch();
        runBatchExpectingFailedJobs(batch, 3);
        List<UUID> failedJobIds =
                linkCrawlFailedJobRepository
                        .findAllByBatchIdFilteredByResolution(Objects.requireNonNull(batch.getId()), false)
                        .stream()
                        .map(failedJob -> Objects.requireNonNull(failedJob.getId()))
                        .toList();

        for (UUID failedJobId : failedJobIds.subList(0, Math.max(0, failedJobIds.size() - 1))) {
            registerFailedJobLink(failedJobId, "관리자가 직접 입력한 제목 " + failedJobId).statusCode(HttpStatus.CREATED.value());
        }
        assertRunStatus(batch, "UNRESOLVED");

        registerFailedJobLink(lastElement(failedJobIds), "관리자가 직접 입력한 마지막 제목").statusCode(HttpStatus.CREATED.value());
        assertRunStatus(batch, "RESOLVED");
    }

    @Test
    @DisplayName("이미 해소된 실패 잡에 링크를 직접 등록하면 409를 주고 링크를 바꾸지 않는다")
    void registeringFailedJobLinkRejectsAlreadyResolvedFailedJob() {
        LinkCrawlBatch batch = saveFailingDateSelectorBatch();
        runBatchExpectingFailedJobs(batch, 3);
        String failedArticleUrl = crawlerBaseUrl + "/article/metric-review";
        UUID failedJobId =
                Objects.requireNonNull(Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                                Objects.requireNonNull(batch.getId()), failedArticleUrl))
                        .getId());
        registerFailedJobLink(failedJobId, "처음 입력한 제목").statusCode(HttpStatus.CREATED.value());

        registerFailedJobLink(failedJobId, "다시 입력한 제목")
                .statusCode(HttpStatus.CONFLICT.value())
                .body("status", equalTo(6010));

        Link linkFoundByUrl = linkRepository.findByUrl(failedArticleUrl);
        assertEquals("처음 입력한 제목", linkFoundByUrl == null ? null : linkFoundByUrl.getTitle());
    }

    @Test
    @DisplayName("존재하지 않는 실패 잡에 링크를 직접 등록하면 실패 잡을 찾을 수 없다는 응답을 준다")
    void registeringFailedJobLinkRejectsUnknownFailedJob() {
        registerFailedJobLink(UUID.randomUUID(), "제목")
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(6009));
    }

    @Test
    @DisplayName("제목 없이 실패 잡에 링크를 직접 등록하면 검증에 실패하고 실패 잡은 미해소로 남는다")
    void registeringFailedJobLinkRequiresTitle() {
        LinkCrawlBatch batch = saveFailingDateSelectorBatch();
        runBatchExpectingFailedJobs(batch, 3);
        UUID failedJobId = Objects.requireNonNull(linkCrawlFailedJobRepository
                .findAllByBatchIdFilteredByResolution(Objects.requireNonNull(batch.getId()), false)
                .iterator()
                .next()
                .getId());

        registerFailedJobLink(failedJobId, " ").statusCode(HttpStatus.BAD_REQUEST.value());

        assertNull(linkCrawlFailedJobRepository.findById(failedJobId).get().getResolvedAt());
    }

    private void runBatchExpectingFailedJobs(LinkCrawlBatch batch, int failedJobCount) {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .post("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.failedJobCount", equalTo(failedJobCount));
    }

    private ValidatableResponse registerFailedJobLink(UUID failedJobId, String title) {
        return given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .contentType("application/json")
                .body(
                        """
                        {
                          "title": "%s",
                          "summary": "관리자가 직접 입력한 요약",
                          "createdAt": "2026-04-20T00:00:00Z"
                        }"""
                                .formatted(title))
                .when()
                .post("/admin/link-crawl-failed-jobs/" + failedJobId + "/links")
                .then();
    }

    private void assertRunStatus(LinkCrawlBatch batch, String expectedStatus) {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data[0].status", equalTo(expectedStatus));
    }

    private void assertRunStatuses(LinkCrawlBatch batch, List<ExpectedRunStatus> expectedStatusesByRunId) {
        ValidatableResponse response = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/link-crawl-batches/" + batch.getId() + "/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(expectedStatusesByRunId.size()));

        for (int index = 0; index < expectedStatusesByRunId.size(); index++) {
            UUID runId = expectedStatusesByRunId.get(index).runId();
            String expectedStatus = expectedStatusesByRunId.get(index).expectedStatus();
            response.body("data[" + index + "].id", equalTo(runId.toString()))
                    .body("data[" + index + "].status", equalTo(expectedStatus))
                    .body("data[" + index + "].hasUnresolvedFailedJobs", equalTo(expectedStatus.equals("UNRESOLVED")));
        }
    }

    private LinkCrawlBatch saveFailingDateSelectorBatch() {
        return linkCrawlBatchRepository.save(LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("날짜 selector 오류 배치")
                .baseUrl(crawlerBaseUrl)
                .pageUriTemplate("/category/engineering?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors(".missing-date")
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .endPage(2)
                .active(true)
                .tagNames("engineering")
                .build());
    }

    private int resolvePage(String query) {
        if (query == null) {
            return 1;
        }
        for (String parameter : query.split("&", -1)) {
            String[] parts = parameter.split("=", 2);
            if (parts[0].equals("page") && parts.length > 1) {
                Integer pageNumber = parseIntOrNull(parts[1]);
                if (pageNumber != null) {
                    return pageNumber;
                }
            }
        }
        return 1;
    }

    private static Integer parseIntOrNull(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Link saveExistingLinkForSource(User sourceCompanyUser, String path, String title) {
        Link existingLink = Link.builder()
                .title(title)
                .url(crawlerBaseUrl + path)
                .summary(title + " summary")
                .build();
        existingLink.setCreatedAt(Instant.parse("2026-04-20T00:00:00Z"));
        Link link = linkRepository.saveAndFlush(existingLink);
        userLinkRepository.saveAndFlush(
                UserLink.builder().user(sourceCompanyUser).link(link).build());

        return link;
    }

    private String longTitlePageHtml() {
        String tooLongTitle = "가".repeat(201);
        String tooLongUrl = "/article/" + "u".repeat(2050);
        return """
                <html>
                  <body>
                    <div class="article-card">
                      <a class="article-link" href="/article/too-long-title">
                        <div class="title">%s</div>
                        <div class="summary">DB 제목 길이를 초과하는 글입니다.</div>
                        <div class="published-date o6bzluc">2026년 4월 17일</div>
                      </a>
                    </div>
                    <div class="article-card">
                      <a class="article-link" href="%s">
                        <div class="title">URL 길이 초과 글</div>
                        <div class="summary">DB URL 길이를 초과하는 글입니다.</div>
                        <div class="published-date o6bzluc">2026년 4월 17일</div>
                      </a>
                    </div>
                    <div class="article-card">
                      <a class="article-link" href="/article/valid-after-long-title">
                        <div class="title">긴 제목 뒤 정상 글</div>
                        <div class="summary">앞선 실패 뒤에도 저장되어야 하는 글입니다.</div>
                        <div class="published-date o6bzluc">2026년 4월 16일</div>
                      </a>
                    </div>
                  </body>
                </html>"""
                .formatted(tooLongTitle, tooLongUrl);
    }

    private String articleDetailHtml(String title, String summary, String createdAtText) {
        return """
                <html>
                  <body>
                    <div class="title">%s</div>
                    <div class="summary">%s</div>
                    <div class="o6bzluc">%s</div>
                  </body>
                </html>"""
                .formatted(title, summary, createdAtText);
    }

    private int pageRequestCount(int page) {
        AtomicInteger pageRequestCount = pageRequestCounts.get(page);
        return pageRequestCount == null ? 0 : pageRequestCount.get();
    }

    // Kotlin의 single()처럼 원소가 정확히 하나일 때만 그 원소를 돌려주고, 아니면 같은 종류의 예외를 던진다.
    private static <T> T singleElement(List<T> elements) {
        if (elements.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (elements.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return elements.get(0);
    }

    // Kotlin의 last()처럼 빈 목록이면 NoSuchElementException을 던진다.
    private static <T> T lastElement(List<T> elements) {
        if (elements.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        return elements.get(elements.size() - 1);
    }

    private record ExpectedRunStatus(UUID runId, String expectedStatus) {}
}
