package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.saveTestCategory
import com.techtaurant.mainserver.search.enums.SearchResultType
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("전체 탭 묶음 검색 통합 테스트")
class SearchSummaryIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var dataSource: DataSource

    @Value("\${spring.datasource.hikari.maximum-pool-size}")
    private var maximumPoolSize: Int = 0

    @Test
    @DisplayName("맞는 글 5개, 조직 1개, 사람 0명이면 글은 앞 3개만 오고 개수는 종류마다 전체 수로 온다")
    fun getSearchSummary_fivePostsOneOrganizationNoUser_returnsFirstThreeAndTotalCounts() {
        // Given
        repeat(5) { savePost(title = "PostgreSQL ${it + 1}편") }
        saveOrganization(name = "PostgreSQL 길드")

        // When
        val response = searchSummary("postgresql")

        // Then
        response
            .body("data.posts.content.title", contains("PostgreSQL 5편", "PostgreSQL 4편", "PostgreSQL 3편"))
            .body("data.posts.totalCount", equalTo(5))
            .body("data.organizations.content.name", contains("PostgreSQL 길드"))
            .body("data.organizations.totalCount", equalTo(1))
            .body("data.users", equalTo(EMPTY_GROUP))
    }

    @Test
    @DisplayName("전체 탭에서도 부제나 카테고리에만 맞는 글을 부제와 함께 보여 주고 전체 수에 넣는다")
    fun getSearchSummary_subtitleAndCategoryMatches_returnsPostsAndTotalCount() {
        // Given
        val author = userRepository.saveTestUser()
        val category = categoryRepository.saveTestCategory(author, "서버 운영")
        val bySubtitle = savePost(title = "첫 글", subtitle = "서버 기초")
        val byCategory = savePost(title = "둘째 글", author = author, category = category, subtitle = "운영 기초")
        savePost(title = "초안", subtitle = "서버 구축", status = PostStatusEnum.DRAFT)
        savePost(title = "비공개", author = author, category = category, status = PostStatusEnum.PRIVATE)

        // When
        val response = searchSummary("서버")

        // Then
        response
            .body("data.posts.totalCount", equalTo(2))
            .body("data.posts.content.id", containsInAnyOrder(bySubtitle.id.toString(), byCategory.id.toString()))
            .body("data.posts.content.excerpt.text", containsInAnyOrder("서버 기초", "운영 기초"))
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["부제단서", "경로단서"])
    @DisplayName("부제나 경로가 맞아도 초안, 개인과 조직의 비공개 글, 차단한 사람의 글은 목록과 전체 수에서 빠진다")
    fun getSearchSummary_hiddenPostMatches_excludesFromListsAndTotalCount(keyword: String) {
        // Given
        val viewer = userRepository.saveTestUser()
        val banned = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = banned))
        val visible = savePost(title = "부제단서 경로단서")
        val own = categoryRepository.saveTestCategory(viewer, "경로단서")
        val other = categoryRepository.saveTestCategory(banned, "경로단서")
        val organizationId = saveOrganization("연구회").id!!
        val organizationCategory =
            categoryRepository.save(Category(user = null, name = "경로단서", path = "경로단서", depth = 1, organizationId = organizationId))
        savePost(title = "초안", author = viewer, status = PostStatusEnum.DRAFT, subtitle = "부제단서", category = own)
        savePost(title = "비공개", author = viewer, status = PostStatusEnum.PRIVATE, subtitle = "부제단서", category = own)
        savePost(title = "조직 글", status = PostStatusEnum.PRIVATE, subtitle = "부제단서", category = organizationCategory)
        savePost(title = "차단", author = banned, subtitle = "부제단서", category = other)

        // When
        val summary = searchSummary(keyword, viewer)
        val posts = search("/open-api/search/posts", keyword, viewer)

        // Then
        summary
            .body("data.posts.content.id", contains(visible.id.toString()))
            .body("data.posts.totalCount", equalTo(1))
        posts.body("data.content.id", contains(visible.id.toString()))
    }

    @Test
    @DisplayName("아이디가 정확히 맞으면 제목이나 이름이 검색어로 시작하는 결과보다 앞서고 사람이 가장 잘 맞는 종류다")
    fun getSearchSummary_exactHandle_returnsUserFirstAndBestMatchTypeUser() {
        // Given
        val user = userRepository.saveTestUser(name = "이수진", handle = "devops.lee")
        userRepository.saveTestUser(name = "devops.lee 모임")
        savePost(title = "devops.lee 입문")

        // When
        val response = searchSummary("devops.lee")

        // Then
        response
            .body("data.bestMatchType", equalTo("USER"))
            .body("data.users.content[0].user.id", equalTo(user.id.toString()))
    }

    @Test
    @DisplayName("아이디나 소개로 찾은 사람도 내가 차단했으면 묶음의 목록과 전체 수에서 빠진다")
    fun getSearchSummary_bannedHandleAndBioMatches_excludesBothFromUsersAndTotalCount() {
        // Given
        val viewer = userRepository.saveTestUser()
        val visible = userRepository.saveTestUser(name = "민지", handle = "cloud.kim")
        val byHandle = userRepository.saveTestUser(name = "서연", handle = "cloud")
        val byBio = userRepository.saveTestUser(name = "수진")
        userRepository.save(byBio.apply { bio = "cloud 개발자" })
        userBanRepository.save(UserBan(user = viewer, bannedUser = byHandle))
        userBanRepository.save(UserBan(user = viewer, bannedUser = byBio))

        // When
        val anonymousResponse = searchSummary("cloud")
        val viewerResponse = searchSummary("cloud", viewer)

        // Then
        anonymousResponse
            .body("data.users.content.user.id", contains(byHandle.id.toString(), visible.id.toString(), byBio.id.toString()))
            .body("data.users.totalCount", equalTo(3))
        viewerResponse
            .body("data.users.content.user.id", contains(visible.id.toString()))
            .body("data.users.totalCount", equalTo(1))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(SearchResultType::class, names = ["ORGANIZATION", "USER"])
    @DisplayName("이름이 검색어와 같은 조직이나 사람은 이름이나 제목이 검색어로 시작하는 다른 종류보다 잘 맞는 결과다")
    fun getSearchSummary_nameEqualsKeyword_returnsItsTypeAsBestMatchType(exactMatchType: SearchResultType) {
        // Given
        fun nameOf(type: SearchResultType) = if (type == exactMatchType) "PostgreSQL" else "PostgreSQL 복구"
        savePost(title = nameOf(SearchResultType.POST))
        saveOrganization(name = nameOf(SearchResultType.ORGANIZATION))
        userRepository.saveTestUser(name = nameOf(SearchResultType.USER))

        // When
        val response = searchSummary("postgresql")

        // Then
        response.body("data.bestMatchType", equalTo(exactMatchType.name))
    }

    @Test
    @DisplayName("본문에만 맞는 글과 소개에만 맞는 조직은 점수가 같으므로 앞선 종류인 글이 가장 잘 맞는 결과다")
    fun getSearchSummary_sameScore_returnsEarlierTypeAsBestMatchType() {
        // Given
        savePost(title = "인덱스 튜닝", content = "본문에서 PostgreSQL을 다룬다")
        saveOrganization(name = "쿼리 연구회", description = "PostgreSQL을 함께 돌본다")

        // When
        val response = searchSummary("postgresql")

        // Then
        response
            .body("data.bestMatchType", equalTo("POST"))
            .body("data.organizations.totalCount", equalTo(1))
    }

    @Test
    @DisplayName("맞는 결과가 없으면 가장 잘 맞는 종류는 null이고 모든 묶음이 0개의 빈 배열이다")
    fun getSearchSummary_noMatch_returnsNullBestMatchTypeAndEmptyGroups() {
        // Given
        savePost(title = "Kotlin 입문")
        saveOrganization(name = "Kotlin 길드")

        // When
        val response = searchSummary("postgresql")

        // Then
        val expectedSummary =
            mapOf(
                "bestMatchType" to null,
                "posts" to EMPTY_GROUP,
                "messages" to EMPTY_GROUP,
                "links" to EMPTY_GROUP,
                "rooms" to EMPTY_GROUP,
                "organizations" to EMPTY_GROUP,
                "users" to EMPTY_GROUP,
            )
        response.body("data", equalTo(expectedSummary))
    }

    @Test
    @DisplayName("로그인한 사람의 묶음은 종류별 목록의 앞 3개와 순서까지 같고, 차단한 사람과 그 글은 개수에서도 빠진다")
    fun getSearchSummary_sameKeywordAsLists_returnsFirstThreeOfEachList() {
        // Given
        val viewer = userRepository.saveTestUser()
        listOf("하나", "하나 둘", "둘 하나", "하나 셋").forEach { name ->
            savePost(title = name)
            saveOrganization(name = name)
            userRepository.saveTestUser(name = name)
        }
        val bannedUser = userRepository.saveTestUser(name = "하나 넷")
        savePost(title = "하나 넷", author = bannedUser)
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))

        // When
        val summary = searchSummary("하나", viewer).extract().jsonPath()
        val lists = GROUP_NAMES.associateWith { search("/open-api/search/$it", "하나", viewer).extract().jsonPath() }

        // Then
        assertThat(lists).allSatisfy { groupName, list ->
            val listContent = list.getList<Map<String, Any?>>("data.content")
            assertThat(listContent).hasSize(4)
            assertThat(summary.getList<Map<String, Any?>>("data.$groupName.content")).isEqualTo(listContent.take(3))
            assertThat(summary.getInt("data.$groupName.totalCount")).isEqualTo(4)
        }
    }

    @Test
    @DisplayName("종류마다 맞는 결과가 3개여도 1개일 때와 같은 DB 조회 횟수로 찾는다")
    fun getSearchSummary_moreResults_keepsStatementCount() {
        // Given
        saveOneOfEachType("하나")
        repeat(3) { saveOneOfEachType("두리 $it") }

        // When
        val oneResultStatementCount = sqlStatementCounter.countStatements { searchSummary("하나").assertContentSizes(1) }
        val threeResultsStatementCount = sqlStatementCounter.countStatements { searchSummary("두리").assertContentSizes(3) }

        // Then
        assertThat(oneResultStatementCount).isPositive()
        assertThat(threeResultsStatementCount).isEqualTo(oneResultStatementCount)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidKeywordRequests")
    @DisplayName("검색어가 없거나 공백뿐이거나 101자이면 400과 검색어 칸의 이유를 받는다")
    fun getSearchSummary_invalidKeyword_returnsBadRequestWithReason(
        situation: String,
        queryParams: Map<String, Any>,
        invalidParameterName: String,
    ) {
        // When
        val response = jwtTokenProvider.requestAs(null).queryParams(queryParams).`when`().get(SUMMARY_PATH).then()

        // Then
        response
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
        val errors = response.extract().jsonPath().getMap<String, String>("data.errors")
        assertThat(errors.keys.map { it.substringAfterLast('.') }).containsExactly(invalidParameterName)
        assertThat(errors.values).allSatisfy { reason -> assertThat(reason).isNotBlank() }
    }

    @Test
    @DisplayName("쓸 수 있는 DB 연결이 하나만 남아 있어도 세 종류를 모두 찾아 답한다")
    fun getSearchSummary_oneConnectionLeft_returnsEveryType() {
        // Given
        saveOneOfEachType("하나")
        val occupiedConnections = List(maximumPoolSize - 1) { dataSource.connection }

        // When
        val response =
            try {
                requestSearch(SUMMARY_PATH, "하나")
            } finally {
                occupiedConnections.forEach { it.close() }
            }

        // Then
        response.statusCode(HttpStatus.OK.value()).assertContentSizes(1)
    }

    @Test
    @DisplayName("종류마다 3초 안에 끝나도 모두 합해 3초를 넘기면 500을 받고, 그동안 한 번에 한 종류만 조회한다")
    fun getSearchSummary_allTypesExceedThreeSecondsInTotal_returnsServerError() {
        // Given
        saveOneOfEachType("하나")
        searchSummary("하나").assertContentSizes(1)
        lateinit var waitingQueryCounts: List<Int>

        // When
        val request =
            TransactionTemplate(transactionManager).execute { transaction ->
                // organizations는 글을 찾을 때도 읽으므로, 조직을 찾을 때만 읽는 표를 잠근다.
                jdbcTemplate.execute("LOCK TABLE organization_members")
                val beforePostsLock = transaction.createSavepoint()
                jdbcTemplate.execute("LOCK TABLE posts")
                val waitingRequest = CompletableFuture.supplyAsync { requestSearch(SUMMARY_PATH, "하나") }
                await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until { countQueriesWaitingForThisTransaction() > 0 }
                waitingQueryCounts =
                    List(22) {
                        Thread.sleep(100)
                        countQueriesWaitingForThisTransaction()
                    }
                // 저장점으로 되돌리면 글 잠금만 풀려, 남은 0.8초를 조직 조회가 이어서 기다린다.
                transaction.rollbackToSavepoint(beforePostsLock)
                runCatching { waitingRequest.get(2, TimeUnit.SECONDS) }
                waitingRequest
            }

        // Then
        request!!.get(10, TimeUnit.SECONDS)
            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
            .body("status", equalTo(998))
        assertThat(waitingQueryCounts.max()).isEqualTo(1)
    }

    @Test
    @DisplayName("API 문서에 getSearchSummary가 있고, 검색어가 필수이며, 400 응답과 비어 있을 수 있는 가장 잘 맞는 종류가 보인다")
    fun getSearchSummary_apiDocs_showRequiredKeywordBadRequestAndOptionalBestMatchType() {
        // When
        val response = jwtTokenProvider.requestAs(null).`when`().get("/v3/api-docs").then()

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("$API_DOCS_PATH.operationId", equalTo("getSearchSummary"))
            .body("$API_DOCS_PATH.parameters.find { it.name == 'keyword' }.required", equalTo(true))
            .body("$API_DOCS_PATH.responses.'400'.content.'application/json'.examples.validation_error.value.status", equalTo(400))
            .body(
                "components.schemas.SearchSummaryResponse.required",
                containsInAnyOrder("posts", "messages", "links", "rooms", "organizations", "users"),
            )
    }

    private fun countQueriesWaitingForThisTransaction(): Int =
        jdbcTemplate.queryForObject(
            "SELECT count(DISTINCT pid) FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid))",
            Int::class.java,
        )!!

    private fun saveOneOfEachType(name: String) {
        savePost(title = name)
        saveOrganization(name = name)
        userRepository.saveTestUser(name = name)
    }

    private fun savePost(
        title: String,
        content: String = "본문",
        author: User = userRepository.saveTestUser(),
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        subtitle: String? = null,
        category: Category? = null,
    ) = postRepository.save(
        Post(
            title = title,
            content = content,
            author = author,
            status = status,
            subtitle = subtitle,
            category = category,
            organizationId = category?.organizationId,
        ),
    )

    private fun saveOrganization(
        name: String,
        description: String? = null,
    ) = organizationRepository.save(Organization(name = name, description = description, logoAttachmentId = null))

    private fun ValidatableResponse.assertContentSizes(size: Int) = GROUP_NAMES.forEach { body("data.$it.content", hasSize<Any>(size)) }

    private fun searchSummary(
        keyword: String,
        viewer: User? = null,
    ): ValidatableResponse = search(SUMMARY_PATH, keyword, viewer)

    private fun search(
        path: String,
        keyword: String,
        viewer: User?,
    ): ValidatableResponse = requestSearch(path, keyword, viewer).statusCode(HttpStatus.OK.value())

    private fun requestSearch(
        path: String,
        keyword: String,
        viewer: User? = null,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).queryParam("keyword", keyword).`when`().get(path).then()

    companion object {
        private const val SUMMARY_PATH = "/open-api/search"
        private const val API_DOCS_PATH = "paths.'$SUMMARY_PATH'.get"
        private val GROUP_NAMES = listOf("posts", "organizations", "users")
        private val EMPTY_GROUP = mapOf("totalCount" to 0, "content" to emptyList<Any>())

        @JvmStatic
        fun invalidKeywordRequests(): List<Arguments> =
            SearchOrganizationIntegrationTest.invalidRequests().filter { it.get().last() == "keyword" }
    }
}
