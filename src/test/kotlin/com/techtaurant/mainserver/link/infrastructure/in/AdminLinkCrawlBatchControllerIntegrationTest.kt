package com.techtaurant.mainserver.link.infrastructure.`in`

import com.sun.net.httpserver.HttpServer
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch
import com.techtaurant.mainserver.link.entity.UserLink
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@DisplayName("AdminLinkCrawlBatchController 통합 테스트")
class AdminLinkCrawlBatchControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var userLinkRepository: UserLinkRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var linkCrawlBatchRepository: LinkCrawlBatchRepository

    @Autowired
    private lateinit var linkCrawlRunRepository: LinkCrawlRunRepository

    @Autowired
    private lateinit var linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminUser: User
    private lateinit var companyUser: User
    private lateinit var adminAccessToken: String
    private lateinit var httpServer: HttpServer
    private lateinit var crawlerBaseUrl: String
    private val pageRequestCounts = ConcurrentHashMap<Int, AtomicInteger>()

    @BeforeEach
    fun setUpTestData() {
        userRepository.deleteAllInBatch()
        pageRequestCounts.clear()

        adminUser =
            userRepository.save(
                User(
                    name = "관리자",
                    email = "admin-${UUID.randomUUID()}@example.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "admin-id-${UUID.randomUUID()}",
                    role = UserRole.ADMIN,
                    profileImageUrl = "https://example.com/admin-profile.jpg",
                ),
            )

        companyUser =
            userRepository.save(
                User(
                    name = "토스",
                    email = "contact@toss.im",
                    provider = OAuthProvider.SYSTEM,
                    identifier = "company-toss",
                    role = UserRole.COMPANY,
                    profileImageUrl = "https://example.com/toss.png",
                ),
            )

        adminAccessToken = jwtTokenProvider.createAccessToken(adminUser.id!!, adminUser.role)

        httpServer = HttpServer.create(InetSocketAddress(0), 0)
        httpServer.createContext("/category/engineering") { exchange ->
            val page = resolvePage(exchange.requestURI.query)
            pageRequestCounts.computeIfAbsent(page) { AtomicInteger() }.incrementAndGet()

            val html =
                when (page) {
                    1 ->
                        """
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
                        </html>
                        """.trimIndent()
                    2 ->
                        """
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
                        </html>
                        """.trimIndent()
                    99 -> longTitlePageHtml()
                    else -> null
                }

            if (html == null) {
                exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.value(), -1)
                exchange.close()
                return@createContext
            }

            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(HttpStatus.OK.value(), bytes.size.toLong())
            exchange.responseBody.use { body -> body.write(bytes) }
        }
        httpServer.createContext("/article") { exchange ->
            val html =
                when (exchange.requestURI.path) {
                    "/article/metric-review" ->
                        articleDetailHtml(
                            title = "Metric Review, 실행을 이끌다",
                            summary = "인사이트는 있는데 실행이 느릴 때, 지표 리뷰로 실행 리듬을 만든 이야기입니다.",
                            createdAtText = "2026년 4월 20일",
                        )
                    "/article/starrocks" ->
                        articleDetailHtml(
                            title = "StarRocks 운영기",
                            summary = "서비스 쿼리가 밀리기 시작했을 때 우리가 선택한 멀티테넌트 격리 전략을 정리했습니다.",
                            createdAtText = "2026년 4월 19일",
                        )
                    "/article/cache-layer" ->
                        articleDetailHtml(
                            title = "Cache Layer 개선기",
                            summary = "반복 조회 부하를 낮추기 위해 캐시 계층을 재설계한 경험을 정리했습니다.",
                            createdAtText = "2026년 4월 18일",
                        )
                    else -> null
                }

            if (html == null) {
                exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.value(), -1)
                exchange.close()
                return@createContext
            }

            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(HttpStatus.OK.value(), bytes.size.toLong())
            exchange.responseBody.use { body -> body.write(bytes) }
        }
        httpServer.start()

        crawlerBaseUrl = "http://localhost:${httpServer.address.port}"
    }

    @AfterEach
    fun tearDownServer() {
        httpServer.stop(0)
    }

    @Test
    @DisplayName("관리자는 회사 배치를 등록하고 수동 실행으로 링크를 수집할 수 있다")
    fun adminCanCreateBatchAndRunManually() {
        val batchId =
            given()
                .contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                    """
                    {
                      "name": "토스 엔지니어링 링크 수집",
                      "baseUrl": "$crawlerBaseUrl",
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
                    }
                    """.trimIndent(),
                ).`when`()
                .post("/admin/companies/${companyUser.id}/link-crawl-batches")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.name", equalTo("토스 엔지니어링 링크 수집"))
                .body("data.endPage", equalTo(2))
                .body("data", not(hasKey("canCrawl")))
                .body("data.tagNames", hasSize<Any>(2))
                .extract()
                .path<String>("data.id")
        assertEquals(2, pageRequestCount(1))
        assertEquals(1, pageRequestCount(2))
        assertEquals(3, linkRepository.findAll().size)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/$batchId/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.collectedCount", equalTo(2))
            .body("data.newLinkCount", equalTo(0))
            .body("data.existingLinkCount", equalTo(2))
            .body("data.skippedCount", equalTo(0))

        val savedLinks = linkRepository.findAllWithTags()
        assertEquals(3, savedLinks.size)
        assertEquals(
            3,
            userLinkRepository.findByUserIdAndLinkIdIn(companyUser.id!!, savedLinks.map { it.id!! }).size,
        )
        assertTrue(savedLinks.all { it.tags.map { tag -> tag.name }.containsAll(listOf("engineering", "backend")) })
        assertEquals(
            "2026-04-20T00:00:00Z",
            savedLinks.first { it.url.endsWith("/article/metric-review") }.createdAt.toString(),
        )

        val savedBatch = linkCrawlBatchRepository.findById(UUID.fromString(batchId)).orElseThrow()
        savedBatch.tagNames = "new-tag"
        linkCrawlBatchRepository.saveAndFlush(savedBatch)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/$batchId/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.collectedCount", equalTo(2))
            .body("data.newLinkCount", equalTo(0))
            .body("data.existingLinkCount", equalTo(2))

        assertEquals(4, pageRequestCount(1))
        assertEquals(1, pageRequestCount(2))
        assertTrue(linkRepository.findAllWithTags().all { link -> link.tags.none { it.name == "new-tag" } })
        assertEquals(null, tagRepository.findByName("new-tag"))
    }

    @Test
    @DisplayName("수집 링크 필드가 DB 길이를 초과해도 정상 링크와 실패 잡을 함께 기록한다")
    fun runRecordsFailedJobAndKeepsValidLinksWhenCrawledFieldsExceedDatabaseLimits() {
        val batch =
            linkCrawlBatchRepository.save(
                LinkCrawlBatch(
                    companyUser = companyUser,
                    name = "긴 제목 실패 기록 배치",
                    baseUrl = crawlerBaseUrl,
                    pageUriTemplate = "/category/engineering?page={page}",
                    itemSelector = ".article-card",
                    articleLinkSelector = "a.article-link",
                    titleSelector = ".title",
                    summarySelector = ".summary",
                    createdAtSelectors = "div.o6bzluc",
                    cronExpression = "0 0 * * * *",
                    startPage = 99,
                    active = true,
                    tagNames = "engineering",
                ),
            )

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.collectedCount", equalTo(1))
            .body("data.newLinkCount", equalTo(1))
            .body("data.failedJobCount", equalTo(2))

        val savedLinks = linkRepository.findAll()
        assertEquals(1, savedLinks.size)
        assertEquals("$crawlerBaseUrl/article/valid-after-long-title", savedLinks.single().url)

        val savedRun = linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(batch.id!!).single()
        val failedJobs = linkCrawlFailedJobRepository.findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(savedRun.id!!)
        assertEquals(2, failedJobs.size)
        assertTrue(failedJobs.any { it.articleUrl == "$crawlerBaseUrl/article/too-long-title" })
        assertTrue(failedJobs.any { it.articleUrl.length == 2048 })
    }

    @Test
    @DisplayName("마지막 페이지가 시작 페이지보다 작으면 배치 등록 요청 검증이 실패한다")
    fun createBatchFailsValidationWhenEndPageIsBeforeStartPage() {
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .body(
                """
                {
                  "name": "페이지 범위 오류 배치",
                  "baseUrl": "$crawlerBaseUrl",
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
                }
                """.trimIndent(),
            ).`when`()
            .post("/admin/companies/${companyUser.id}/link-crawl-batches")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(400))
            .body("data.errors.pageRangeValid", equalTo("endPage는 startPage보다 작을 수 없습니다"))

        assertTrue(linkCrawlBatchRepository.findAll().isEmpty())
    }

    @Test
    @DisplayName("첫 페이지에서 링크를 하나도 수집할 수 없으면 배치 등록이 실패한다")
    fun createBatchFailsWhenFirstPageHasNoCrawlableLink() {
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .body(
                """
                {
                  "name": "수집 불가 배치",
                  "baseUrl": "$crawlerBaseUrl",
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
                }
                """.trimIndent(),
            ).`when`()
            .post("/admin/companies/${companyUser.id}/link-crawl-batches")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(6007))

        assertEquals(1, pageRequestCount(1))
        assertTrue(linkCrawlBatchRepository.findAll().isEmpty())
    }

    @Test
    @DisplayName("배치 등록 시 생성일을 수집할 수 없으면 등록이 실패한다")
    fun createBatchFailsWhenCreatedAtCannotBeCollected() {
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .body(
                """
                {
                  "name": "날짜 selector 오류 배치",
                  "baseUrl": "$crawlerBaseUrl",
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
                }
                """.trimIndent(),
            ).`when`()
            .post("/admin/companies/${companyUser.id}/link-crawl-batches")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(6006))

        assertEquals(1, pageRequestCount(1))
        assertTrue(linkCrawlBatchRepository.findAll().isEmpty())
    }

    @Test
    @DisplayName("관리자는 실행 이력을 조회하고 미해소 실패 잡을 재시도해 모두 해소되면 RESOLVED 상태가 된다")
    fun adminCanReviewRunsAndRetryUnresolvedFailedJobsUntilResolved() {
        val batch =
            linkCrawlBatchRepository.save(
                LinkCrawlBatch(
                    companyUser = companyUser,
                    name = "날짜 selector 오류 배치",
                    baseUrl = crawlerBaseUrl,
                    pageUriTemplate = "/category/engineering?page={page}",
                    itemSelector = ".article-card",
                    articleLinkSelector = "a.article-link",
                    titleSelector = ".title",
                    summarySelector = ".summary",
                    createdAtSelectors = ".missing-date",
                    cronExpression = "0 0 * * * *",
                    startPage = 1,
                    endPage = 2,
                    active = true,
                    tagNames = "engineering",
                ),
            )

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.collectedCount", equalTo(0))
            .body("data.newLinkCount", equalTo(0))
            .body("data.failedJobCount", equalTo(3))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(1))
            .body("data[0].batchId", equalTo(batch.id.toString()))
            .body("data[0].triggerType", equalTo("MANUAL"))
            .body("data[0].status", equalTo("UNRESOLVED"))
            .body("data[0].failedJobCount", equalTo(3))
            .body("data[0].hasUnresolvedFailedJobs", equalTo(true))

        val runId = linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(batch.id!!).single().id!!

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-runs/$runId/failed-jobs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(3))
            .body("data[0].lastRunId", equalTo(runId.toString()))
            .body("data[0].batchId", equalTo(batch.id.toString()))
            .body("data[0]", not(hasKey("resolved")))
            .body("data[0].resolvedAt", equalTo(null))
            .body("data[0].failureCount", equalTo(1))
            .body("data[0].errorStatusCode", equalTo(6006))

        batch.createdAtSelectors = "div.o6bzluc"
        linkCrawlBatchRepository.saveAndFlush(batch)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-runs/$runId/failed-job-retries")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.retriedCount", equalTo(3))
            .body("data.resolvedCount", equalTo(3))
            .body("data.stillUnresolvedCount", equalTo(0))
            .body("data.runStatus", equalTo("RESOLVED"))

        assertEquals(3, linkRepository.findAll().size)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-runs/$runId/failed-jobs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(0))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(1))
            .body("data[0].status", equalTo("RESOLVED"))
            .body("data[0].hasUnresolvedFailedJobs", equalTo(false))
    }

    @Test
    @DisplayName("기존 URL이 새 회사에 연결되면 다음 페이지까지 수집한다")
    fun runBatchContinuesWhenExistingLinksAreNewlyConnectedToCompany() {
        val anotherCompany =
            userRepository.save(
                User(
                    name = "다른 회사",
                    email = "another-${UUID.randomUUID()}@example.com",
                    provider = OAuthProvider.SYSTEM,
                    identifier = "company-another-${UUID.randomUUID()}",
                    role = UserRole.COMPANY,
                    profileImageUrl = "https://example.com/another.png",
                ),
            )
        val existingLinks =
            listOf(
                saveExistingLinkForSource(anotherCompany, "/article/metric-review", "Metric Review, 실행을 이끌다"),
                saveExistingLinkForSource(anotherCompany, "/article/starrocks", "StarRocks 운영기"),
                saveExistingLinkForSource(anotherCompany, "/article/cache-layer", "Cache Layer 개선기"),
            )

        val batch =
            linkCrawlBatchRepository.save(
                LinkCrawlBatch(
                    companyUser = companyUser,
                    name = "토스 기존 링크 연결 배치",
                    baseUrl = crawlerBaseUrl,
                    pageUriTemplate = "/category/engineering?page={page}",
                    itemSelector = ".article-card",
                    articleLinkSelector = "a.article-link",
                    titleSelector = ".title",
                    summarySelector = ".summary",
                    createdAtSelectors = "div.o6bzluc",
                    cronExpression = "0 0 * * * *",
                    startPage = 1,
                    endPage = 2,
                    active = true,
                    tagNames = "engineering",
                ),
            )

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.collectedCount", equalTo(3))
            .body("data.newLinkCount", equalTo(0))
            .body("data.existingLinkCount", equalTo(3))
            .body("data.skippedCount", equalTo(0))

        val existingLinkIds = existingLinks.map { it.id!! }
        assertEquals(1, pageRequestCount(1))
        assertEquals(1, pageRequestCount(2))
        assertEquals(3, userLinkRepository.findByUserIdAndLinkIdIn(companyUser.id!!, existingLinkIds).size)
        assertEquals(3, userLinkRepository.findByUserIdAndLinkIdIn(anotherCompany.id!!, existingLinkIds).size)
    }

    @Test
    @DisplayName("같은 URL이 여러 실행에서 실패하면 배치 실패 잡은 한 건으로 누적되고 이전 실행은 이월되며, 이후 수집에 성공하면 마지막 실패 실행이 해소된다")
    fun batchFailedJobsAccumulateAcrossRunsAndResolveOnSuccessfulCrawl() {
        val batch = saveFailingDateSelectorBatch()

        repeat(2) {
            given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .`when`()
                .post("/admin/link-crawl-batches/${batch.id}/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.failedJobCount", equalTo(3))
        }

        val (secondRunId, firstRunId) = linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(batch.id!!).map { it.id!! }
        assertRunStatuses(batch, listOf(secondRunId to "UNRESOLVED", firstRunId to "CARRIED_OVER"))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-runs/$firstRunId/failed-job-retries")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.retriedCount", equalTo(0))
            .body("data.runStatus", equalTo("CARRIED_OVER"))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/failed-jobs?resolved=false")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(3))
            .body("data[0].failureCount", equalTo(2))
            .body("data[0].batchId", equalTo(batch.id.toString()))

        batch.createdAtSelectors = "div.o6bzluc"
        linkCrawlBatchRepository.saveAndFlush(batch)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.failedJobCount", equalTo(0))

        val thirdRunId = linkCrawlRunRepository.findAllByBatchIdOrderByStartedAtDesc(batch.id!!).first().id!!
        assertRunStatuses(batch, listOf(thirdRunId to "COMPLETED", secondRunId to "RESOLVED", firstRunId to "CARRIED_OVER"))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/failed-jobs?resolved=false")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(0))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/failed-jobs?resolved=true")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(3))

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/failed-jobs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(3))
    }

    @Test
    @DisplayName("실패 잡에 링크를 직접 등록하면 그 URL로 배치 태그가 붙은 링크가 회사 소유로 등록되고 실패 잡이 해소된다")
    fun registeringFailedJobLinkCreatesCompanyOwnedLinkAndResolvesFailedJob() {
        val batch = saveFailingDateSelectorBatch()
        runBatchExpectingFailedJobs(batch, 3)
        val failedArticleUrl = "$crawlerBaseUrl/article/metric-review"
        val failedJob = linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(batch.id!!, failedArticleUrl)!!

        registerFailedJobLink(failedJob.id!!, title = "관리자가 직접 입력한 제목")
            .statusCode(HttpStatus.CREATED.value())

        val registeredLink = linkRepository.findByIdWithTags(linkRepository.findByUrl(failedArticleUrl)!!.id!!)!!
        assertEquals("관리자가 직접 입력한 제목", registeredLink.title)
        assertEquals("관리자가 직접 입력한 요약", registeredLink.summary)
        assertEquals(Instant.parse("2026-04-20T00:00:00Z"), registeredLink.createdAt)
        assertEquals(listOf("engineering"), registeredLink.tags.map { it.name })
        assertEquals(1, userLinkRepository.findByUserIdAndLinkIdIn(companyUser.id!!, listOf(registeredLink.id!!)).size)
        assertEquals(0, userLinkRepository.findByUserIdAndLinkIdIn(adminUser.id!!, listOf(registeredLink.id!!)).size)
        assertNotNull(linkCrawlFailedJobRepository.findById(failedJob.id!!).get().resolvedAt)

        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/failed-jobs?resolved=false")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", hasSize<Any>(2))
            .body("data.articleUrl", not(hasItem(failedArticleUrl)))
    }

    @Test
    @DisplayName("실행의 마지막 미해소 실패 잡까지 링크를 직접 등록하면 실행 이력 상태가 RESOLVED로 전환된다")
    fun registeringLinkForLastUnresolvedFailedJobMarksRunResolved() {
        val batch = saveFailingDateSelectorBatch()
        runBatchExpectingFailedJobs(batch, 3)
        val failedJobIds = linkCrawlFailedJobRepository.findAllByBatchIdFilteredByResolution(batch.id!!, resolved = false).map { it.id!! }

        failedJobIds.dropLast(1).forEach { failedJobId ->
            registerFailedJobLink(failedJobId, title = "관리자가 직접 입력한 제목 $failedJobId")
                .statusCode(HttpStatus.CREATED.value())
        }
        assertRunStatus(batch, "UNRESOLVED")

        registerFailedJobLink(failedJobIds.last(), title = "관리자가 직접 입력한 마지막 제목")
            .statusCode(HttpStatus.CREATED.value())
        assertRunStatus(batch, "RESOLVED")
    }

    @Test
    @DisplayName("이미 해소된 실패 잡에 링크를 직접 등록하면 409를 주고 링크를 바꾸지 않는다")
    fun registeringFailedJobLinkRejectsAlreadyResolvedFailedJob() {
        val batch = saveFailingDateSelectorBatch()
        runBatchExpectingFailedJobs(batch, 3)
        val failedArticleUrl = "$crawlerBaseUrl/article/metric-review"
        val failedJobId = linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(batch.id!!, failedArticleUrl)!!.id!!
        registerFailedJobLink(failedJobId, title = "처음 입력한 제목")
            .statusCode(HttpStatus.CREATED.value())

        registerFailedJobLink(failedJobId, title = "다시 입력한 제목")
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(6010))

        assertEquals("처음 입력한 제목", linkRepository.findByUrl(failedArticleUrl)?.title)
    }

    @Test
    @DisplayName("존재하지 않는 실패 잡에 링크를 직접 등록하면 실패 잡을 찾을 수 없다는 응답을 준다")
    fun registeringFailedJobLinkRejectsUnknownFailedJob() {
        registerFailedJobLink(UUID.randomUUID(), title = "제목")
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(6009))
    }

    @Test
    @DisplayName("제목 없이 실패 잡에 링크를 직접 등록하면 검증에 실패하고 실패 잡은 미해소로 남는다")
    fun registeringFailedJobLinkRequiresTitle() {
        val batch = saveFailingDateSelectorBatch()
        runBatchExpectingFailedJobs(batch, 3)
        val failedJobId = linkCrawlFailedJobRepository.findAllByBatchIdFilteredByResolution(batch.id!!, resolved = false).first().id!!

        registerFailedJobLink(failedJobId, title = " ")
            .statusCode(HttpStatus.BAD_REQUEST.value())

        assertNull(linkCrawlFailedJobRepository.findById(failedJobId).get().resolvedAt)
    }

    @Test
    @DisplayName("www., 끝 /, 추적 파라미터만 다른 주소를 다시 수집하면 링크와 회사 연결이 하나로 유지된다")
    fun runBatch_sameArticleWithDifferentUrl_keepsSingleLink() {
        // Given
        collectArticle("https://www.example.com/a/").body("data.newLinkCount", equalTo(1))

        // When
        val response = collectArticle("https://example.com/a?utm_source=x")

        // Then
        val linkIds = linkRepository.findAll().map { it.id!! }
        assertEquals(1, linkIds.size)
        assertEquals(1, userLinkRepository.findByUserIdAndLinkIdIn(companyUser.id!!, linkIds).size)
        response.body("data.existingLinkCount", equalTo(1)).body("data.failedJobCount", equalTo(0))
    }

    @Test
    @DisplayName("정규 주소가 비어 있는 옛 링크를 다시 수집하면 그 링크를 그대로 쓰고 정규 주소를 채운다")
    fun runBatch_existingLinkWithoutCanonicalUrl_fillsCanonicalUrl() {
        // Given
        val url = "https://www.example.com/a/"
        val existingLink = linkRepository.save(Link(title = "옛 제목", url = url, summary = "옛 요약", viewCount = 3, likeCount = 2))

        // When
        val response = collectArticle(url)

        // Then
        response.body("data.existingLinkCount", equalTo(1)).body("data.failedJobCount", equalTo(0))
        assertEquals(
            mapOf("id" to existingLink.id, "view_count" to 3L, "like_count" to 2L, "canonical_url" to "https://example.com/a"),
            jdbcTemplate.queryForMap("SELECT id, view_count, like_count, canonical_url FROM links"),
        )
    }

    @Test
    @DisplayName("정규화할 수 없는 주소도 저장하고 스킴만 https로 바꿔 정규 주소로 쓴다")
    fun runBatch_unreadableUrl_savesLinkWithHttpsCanonicalUrl() {
        // Given
        val url = "http://localhost:${httpServer.address.port}/a"

        // When
        val response = collectArticle(url)

        // Then
        response.body("data.newLinkCount", equalTo(1)).body("data.failedJobCount", equalTo(0))
        assertEquals(
            mapOf("url" to url, "canonical_url" to "https://localhost:${httpServer.address.port}/a"),
            jdbcTemplate.queryForMap("SELECT url, canonical_url FROM links"),
        )
    }

    @Test
    @DisplayName("사용자가 등록한 링크를 다시 수집하면 제목과 요약, 등록 시각을 유지하고 회사만 연결한다")
    fun runBatch_userRegisteredLink_connectsCompanyWithoutChangingContent() {
        // Given
        val url = "https://example.com/article"
        val link =
            linkRepository.save(
                Link(
                    title = "등록한 제목",
                    url = url,
                    summary = "등록한 요약",
                    createdAt = Instant.parse("2026-05-01T12:00:00Z"),
                    canonicalUrl = url,
                    registrantUserId = userRepository.saveTestUser().id,
                ),
            )

        // When
        val response = collectArticle(url)

        // Then
        response.body("data.existingLinkCount", equalTo(1)).body("data.failedJobCount", equalTo(0))
        assertNotNull(userLinkRepository.findByUserIdAndLinkId(companyUser.id!!, link.id!!))
        val collected = linkRepository.findAll().single()
        assertEquals(link.id, collected.id)
        assertEquals(
            Triple(link.title, link.summary, link.createdAt),
            Triple(collected.title, collected.summary, collected.createdAt),
        )
    }

    private fun collectArticle(articleUrl: String): ValidatableResponse {
        val listPath = "/articles/${UUID.randomUUID()}"
        val html =
            """
            <div class="article-card">
              <a class="article-link" href="$articleUrl"><div class="title">글</div></a>
              <div class="summary">수집한 요약</div>
              <div class="published-date">2026-04-20</div>
            </div>
            """.trimIndent()
        httpServer.createContext(listPath) { exchange ->
            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(HttpStatus.OK.value(), bytes.size.toLong())
            exchange.responseBody.use { body -> body.write(bytes) }
        }
        val batch =
            linkCrawlBatchRepository.save(
                LinkCrawlBatch(
                    companyUser = companyUser,
                    name = "주소 정규화 배치",
                    baseUrl = crawlerBaseUrl,
                    pageUriTemplate = "$listPath?page={page}",
                    itemSelector = ".article-card",
                    articleLinkSelector = "a.article-link",
                    titleSelector = ".title",
                    summarySelector = ".summary",
                    createdAtSelectors = ".published-date",
                    cronExpression = "0 0 * * * *",
                ),
            )
        return given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
    }

    private fun runBatchExpectingFailedJobs(
        batch: LinkCrawlBatch,
        failedJobCount: Int,
    ) {
        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .post("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.failedJobCount", equalTo(failedJobCount))
    }

    private fun registerFailedJobLink(
        failedJobId: UUID,
        title: String,
    ): ValidatableResponse {
        return given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .contentType("application/json")
            .body(
                """
                {
                  "title": "$title",
                  "summary": "관리자가 직접 입력한 요약",
                  "createdAt": "2026-04-20T00:00:00Z"
                }
                """.trimIndent(),
            )
            .`when`()
            .post("/admin/link-crawl-failed-jobs/$failedJobId/links")
            .then()
    }

    private fun assertRunStatus(
        batch: LinkCrawlBatch,
        expectedStatus: String,
    ) {
        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
            .`when`()
            .get("/admin/link-crawl-batches/${batch.id}/runs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data[0].status", equalTo(expectedStatus))
    }

    private fun assertRunStatuses(
        batch: LinkCrawlBatch,
        expectedStatusesByRunId: List<Pair<UUID, String>>,
    ) {
        val response =
            given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .`when`()
                .get("/admin/link-crawl-batches/${batch.id}/runs")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize<Any>(expectedStatusesByRunId.size))

        expectedStatusesByRunId.forEachIndexed { index, (runId, expectedStatus) ->
            response
                .body("data[$index].id", equalTo(runId.toString()))
                .body("data[$index].status", equalTo(expectedStatus))
                .body("data[$index].hasUnresolvedFailedJobs", equalTo(expectedStatus == "UNRESOLVED"))
        }
    }

    private fun saveFailingDateSelectorBatch(): LinkCrawlBatch {
        return linkCrawlBatchRepository.save(
            LinkCrawlBatch(
                companyUser = companyUser,
                name = "날짜 selector 오류 배치",
                baseUrl = crawlerBaseUrl,
                pageUriTemplate = "/category/engineering?page={page}",
                itemSelector = ".article-card",
                articleLinkSelector = "a.article-link",
                titleSelector = ".title",
                summarySelector = ".summary",
                createdAtSelectors = ".missing-date",
                cronExpression = "0 0 * * * *",
                startPage = 1,
                endPage = 2,
                active = true,
                tagNames = "engineering",
            ),
        )
    }

    private fun resolvePage(query: String?): Int {
        return query?.split("&")
            ?.mapNotNull { parameter ->
                val parts = parameter.split("=", limit = 2)
                if (parts.firstOrNull() == "page") {
                    parts.getOrNull(1)?.toIntOrNull()
                } else {
                    null
                }
            }?.firstOrNull()
            ?: 1
    }

    private fun saveExistingLinkForSource(
        sourceCompanyUser: User,
        path: String,
        title: String,
    ): Link {
        val link =
            linkRepository.saveAndFlush(
                Link(
                    title = title,
                    url = "$crawlerBaseUrl$path",
                    summary = "$title summary",
                ).apply {
                    createdAt = Instant.parse("2026-04-20T00:00:00Z")
                },
            )
        userLinkRepository.saveAndFlush(UserLink(user = sourceCompanyUser, link = link))

        return link
    }

    private fun longTitlePageHtml(): String {
        val tooLongTitle = "가".repeat(201)
        val tooLongUrl = "/article/${"u".repeat(2050)}"
        return """
            <html>
              <body>
                <div class="article-card">
                  <a class="article-link" href="/article/too-long-title">
                    <div class="title">$tooLongTitle</div>
                    <div class="summary">DB 제목 길이를 초과하는 글입니다.</div>
                    <div class="published-date o6bzluc">2026년 4월 17일</div>
                  </a>
                </div>
                <div class="article-card">
                  <a class="article-link" href="$tooLongUrl">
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
            </html>
            """.trimIndent()
    }

    private fun articleDetailHtml(
        title: String,
        summary: String,
        createdAtText: String,
    ): String {
        return """
            <html>
              <body>
                <div class="title">$title</div>
                <div class="summary">$summary</div>
                <div class="o6bzluc">$createdAtText</div>
              </body>
            </html>
            """.trimIndent()
    }

    private fun pageRequestCount(page: Int): Int {
        return pageRequestCounts[page]?.get() ?: 0
    }
}
