package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.saveTestCategory
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("글 검색 목록 통합 테스트")
class SearchPostIntegrationTest : IntegrationTest() {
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

    @Test
    @DisplayName("본문 2,000자 뒤에만 검색어가 있는 글도 검색어 둘레의 글자와 함께 나온다")
    fun getSearchPosts_keywordAfter2000Characters_returnsExcerptAroundKeyword() {
        // Given
        val postId = savePost(title = "비동기 I/O", content = "${"가".repeat(2_000)} io_uring을 고를 수 있어요.")

        // When
        val response = searchPosts("keyword" to "io_uring")

        // Then
        response
            .body("data.content.id", contains(postId.toString()))
            .body("data.content[0].excerpt.text", containsString("io_uring"))
            .body("data.content[0].excerpt.isCutAtStart", equalTo(true))
            .body("data.content[0].excerpt.isCutAtEnd", equalTo(false))
            .body("data.content[0].readingMinutes", equalTo(5))
    }

    @Test
    @DisplayName("부제에만 검색어가 있어도 찾고 부제의 첫 일치 앞 40자와 뒤 90자를 보여 준다")
    fun getSearchPosts_keywordOnlyInSubtitle_returnsExcerptAroundFirstMatch() {
        // Given
        val subtitle = "${"가".repeat(45)}Kotlin${"나".repeat(95)}Kotlin"
        val postId = savePost(title = "코루틴", subtitle = subtitle)

        // When
        val response = searchPosts("keyword" to "kotlin")

        // Then
        response
            .body("data.content.id", contains(postId.toString()))
            .body("data.content[0].excerpt.text", equalTo("${"가".repeat(40)}Kotlin${"나".repeat(90)}"))
            .body("data.content[0].excerpt.isCutAtStart", equalTo(true))
            .body("data.content[0].excerpt.isCutAtEnd", equalTo(true))
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["본문", "본문도 Kotlin을 다룬다"])
    @DisplayName("제목이 맞으면 본문 일치 여부와 관계없이 130자가 넘는 부제도 통째로 보여 준다")
    fun getSearchPosts_titleMatchWithSubtitle_returnsWholeSubtitle(content: String) {
        // Given
        val subtitle = "가".repeat(150)
        savePost(title = "Kotlin 입문", subtitle = subtitle, content = content)

        // When
        val response = searchPosts("keyword" to "kotlin")

        // Then
        response
            .body("data.content[0].excerpt.text", equalTo(subtitle))
            .body("data.content[0].excerpt.isCutAtStart", equalTo(false))
            .body("data.content[0].excerpt.isCutAtEnd", equalTo(false))
    }

    @Test
    @DisplayName("부제와 본문이 함께 맞으면 부제의 일치 둘레를 먼저 보여 준다")
    fun getSearchPosts_subtitleAndContentMatch_prefersSubtitle() {
        // Given
        savePost(title = "동시성", subtitle = "Kotlin 입문", content = "Kotlin 예제")

        // When
        val response = searchPosts("keyword" to "kotlin")

        // Then
        response.body("data.content[0].excerpt.text", equalTo("Kotlin 입문"))
    }

    @Test
    @DisplayName("부제가 있어도 본문에만 맞으면 본문 평문의 첫 일치 앞 40자와 뒤 90자를 보여 준다")
    fun getSearchPosts_keywordOnlyInContent_returnsExcerptAroundFirstPlainTextMatch() {
        // Given
        val content = "${"가".repeat(45)}**Kotlin**${"나".repeat(95)}Kotlin"
        savePost(title = "코루틴", subtitle = "입문", content = content)

        // When
        val response = searchPosts("keyword" to "kotlin")

        // Then
        response
            .body("data.content[0].excerpt.text", equalTo("${"가".repeat(40)}Kotlin${"나".repeat(90)}"))
            .body("data.content[0].excerpt.isCutAtStart", equalTo(true))
            .body("data.content[0].excerpt.isCutAtEnd", equalTo(true))
    }

    @Test
    @DisplayName("링크 주소에만 맞으면 부제 전체를, 부제 없이 제목에만 맞으면 본문 평문 앞 130자를 보여 준다")
    fun getSearchPosts_noPlainTextMatch_returnsSubtitleOrFirst130Characters() {
        // Given
        val subtitle = "가".repeat(150)
        savePost(title = "문서", subtitle = subtitle, content = "[참고](https://example.com/kotlin)")
        savePost(title = "Kotlin", content = "## ${"나".repeat(140)}")

        // When
        val response = searchPosts("keyword" to "kotlin")

        // Then
        response
            .body("data.content.excerpt.text", contains("나".repeat(130), subtitle))
            .body("data.content.excerpt.isCutAtStart", contains(false, false))
            .body("data.content.excerpt.isCutAtEnd", contains(true, false))
    }

    @Test
    @DisplayName("다른 사람의 같은 경로를 상위 이름으로 찾아도 두 글이 나오고 부제가 없을 때만 본문 평문 앞 130자를 보여 준다")
    fun getSearchPosts_sameCategoryPathAcrossAuthors_returnsBothExcerpts() {
        // Given
        val subtitle = "가".repeat(150)
        val firstAuthor = userRepository.saveTestUser()
        val secondAuthor = userRepository.saveTestUser()
        val content = "## ${"나".repeat(140)}"
        val first = savePost("첫 글", author = firstAuthor, category = saveChildCategory(firstAuthor), subtitle = subtitle, daysAfter = 2)
        val second = savePost("둘째 글", author = secondAuthor, category = saveChildCategory(secondAuthor), content = content)
        savePost(title = "다른 분류", author = firstAuthor, category = categoryRepository.saveTestCategory(firstAuthor, "다른말"))

        // When
        val response = searchPosts("keyword" to "고유낱말")

        // Then
        response
            .body("data.content.id", contains(first.toString(), second.toString()))
            .body("data.content.excerpt.text", contains(subtitle, "나".repeat(130)))
            .body("data.content.excerpt.isCutAtStart", contains(false, false))
            .body("data.content.excerpt.isCutAtEnd", contains(false, true))
    }

    @Test
    @DisplayName("하위 경로에만 맞으면 그 카테고리의 글만 나오고 상위 카테고리의 글은 나오지 않는다")
    fun getSearchPosts_childCategoryMatch_excludesParentPosts() {
        // Given
        val author = userRepository.saveTestUser()
        val child = saveChildCategory(author)
        savePost(title = "상위 글", author = author, category = child.parent)
        val childPost = savePost(title = "하위 글", author = author, category = child)

        // When
        val response = searchPosts("keyword" to "아래")

        // Then
        response.body("data.content.id", contains(childPost.toString()))
    }

    @Test
    @DisplayName("조직 글에는 조직 이름이 있고 개인 글에는 없다")
    fun getSearchPosts_personalAndOrganizationPosts_returnsOrganizationNameOnlyForOrganizationPost() {
        // Given
        val personalAuthor = userRepository.saveTestUser()
        val organizationAuthor = userRepository.saveTestUser()
        val organizationId = organizationRepository.saveTestOrganization(name = "운영 DB 길드").id!!
        savePost(title = "PostgreSQL 개인 글", daysAfter = 2, author = personalAuthor)
        savePost(title = "PostgreSQL 조직 글", daysAfter = 1, author = organizationAuthor, organizationId = organizationId)

        // When
        val response = searchPosts("keyword" to "postgresql")

        // Then
        response
            .body("data.content.title", contains("PostgreSQL 개인 글", "PostgreSQL 조직 글"))
            .body("data.content.authorName", contains(personalAuthor.name, organizationAuthor.name))
            .body("data.content.organizationName", contains(nullValue(), equalTo("운영 DB 길드")))
    }

    @Test
    @DisplayName("글 5개를 2개씩 이어 찾으면 제목이 잘 맞는 글부터 겹치거나 빠지지 않고 나오고 마지막 페이지에서 끝난다")
    fun getSearchPosts_followingNextCursor_returnsEveryPostOnceInOrder() {
        // Given
        val postIdsInOrder =
            listOf(
                savePost(title = "PostgreSQL", daysAfter = 1),
                savePost(title = "PostgreSQL 복구", daysAfter = 3),
                savePost(title = "PostgreSQL 백업", daysAfter = 2),
                savePost(title = "처음 쓰는 PostgreSQL", daysAfter = 4),
                savePost(title = "인덱스 튜닝", content = "본문에서 PostgreSQL을 다룬다", daysAfter = 5),
            ).map { it.toString() }

        // When
        val firstPage = searchPosts("keyword" to "postgresql", "size" to 2).extract().jsonPath()
        val pages =
            generateSequence(firstPage) { page ->
                page.getString("data.nextCursor")?.let { cursor ->
                    searchPosts("keyword" to "postgresql", "size" to 2, "cursor" to cursor).extract().jsonPath()
                }
            }.take(postIdsInOrder.size).toList()

        // Then
        assertThat(pages.map { it.getList<String>("data.content.id") }).isEqualTo(postIdsInOrder.chunked(2))
        assertThat(pages.map { it.getBoolean("data.hasNext") }).containsExactly(true, true, false)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    @DisplayName("검색어가 없거나 공백뿐이거나 101자이거나, 페이지 크기가 0이면 400과 그 칸의 이유를 받는다")
    fun getSearchPosts_invalidRequest_returnsBadRequestWithReason(
        situation: String,
        queryParams: Map<String, Any>,
        invalidParameterName: String,
    ) {
        // When
        val response = requestSearchPosts(queryParams)

        // Then
        response
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
        val errors = response.extract().jsonPath().getMap<String, String>("data.errors")
        assertThat(errors.keys.map { it.substringAfterLast('.') }).containsExactly(invalidParameterName)
        assertThat(errors.values).allSatisfy { reason -> assertThat(reason).isNotBlank() }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["U+3000", "U+00A0", "U+3000 U+001C", "U+3000 U+001D", "U+3000 U+001E", "U+3000 U+001F"])
    @DisplayName("눈에 보이지 않는 공백 글자만으로 찾으면 공개 글이 있어도 400과 검색어 칸의 이유를 받는다")
    fun getSearchPosts_invisibleWhitespaceOnlyKeyword_returnsBadRequestWithReason(codePoints: String) {
        // Given
        savePost(title = "PostgreSQL")
        val keyword = codePoints.split(" ").joinToString("") { Character.toString(it.removePrefix("U+").toInt(radix = 16)) }

        // When
        val response = requestSearchPosts(mapOf("keyword" to keyword))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value())
        val errors = response.extract().jsonPath().getMap<String, String>("data.errors")
        assertThat(errors.keys.map { it.substringAfterLast('.') }).containsExactly("keyword")
        assertThat(errors.values).allSatisfy { reason -> assertThat(reason).isNotBlank() }
    }

    @Test
    @DisplayName("풀 수 없는 커서로 찾으면 맞는 글이 있어도 빈 페이지를 받는다")
    fun getSearchPosts_brokenCursor_returnsEmptyPage() {
        // Given
        val postId = savePost(title = "PostgreSQL")

        // When
        val firstPage = searchPosts("keyword" to "postgresql")
        val brokenCursorPage = searchPosts("keyword" to "postgresql", "cursor" to "broken-cursor")

        // Then
        firstPage.body("data.content.id", contains(postId.toString()))
        brokenCursorPage
            .body("data.content", empty<Any>())
            .body("data.hasNext", equalTo(false))
            .body("data.nextCursor", nullValue())
    }

    @Test
    @DisplayName("로그인해도 자기 비공개 글과 차단한 사람의 글은 나오지 않는다")
    fun getSearchPosts_ownPrivatePostAndBannedAuthorPost_areExcluded() {
        // Given
        val viewer = userRepository.saveTestUser()
        val bannedAuthor = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedAuthor))
        val visiblePostId = savePost(title = "PostgreSQL 공개 글")
        savePost(title = "PostgreSQL 비공개 글", author = viewer, status = PostStatusEnum.PRIVATE)
        savePost(title = "PostgreSQL 차단한 사람의 글", author = bannedAuthor)

        // When
        val response = searchPosts("keyword" to "postgresql", viewer = viewer)

        // Then
        response.body("data.content.id", contains(visiblePostId.toString()))
    }

    @Test
    @DisplayName("맞는 글이 20개여도 1개일 때와 같은 DB 조회 횟수로 찾는다")
    fun getSearchPosts_morePosts_keepsStatementCount() {
        // Given
        saveOrganizationPost(title = "PostgreSQL 백업")
        repeat(20) { saveOrganizationPost(title = "Kotlin 입문 $it") }

        // When
        val onePostStatementCount =
            sqlStatementCounter.countStatements {
                searchPosts("keyword" to "postgresql").body("data.content", hasSize<Any>(1))
            }
        val twentyPostsStatementCount =
            sqlStatementCounter.countStatements {
                searchPosts("keyword" to "kotlin").body("data.content", hasSize<Any>(20))
            }

        // Then
        assertThat(onePostStatementCount).isPositive()
        assertThat(twentyPostsStatementCount).isEqualTo(onePostStatementCount)
    }

    @Test
    @DisplayName("카테고리와 글이 1개에서 20개로 늘어도 경로 조회 한 번만 더해 글을 찾는다")
    fun getSearchPosts_moreMatchingCategories_addsOnePathQuery() {
        // Given
        val author = userRepository.saveTestUser()
        repeat(20) {
            val name = "검색분류 $it"
            savePost(title = name, author = author, category = categoryRepository.saveTestCategory(author, name))
        }

        // When
        val one = sqlStatementCounter.collectStatements { searchPosts("keyword" to "분류 19").body("data.content", hasSize<Any>(1)) }
        val many = sqlStatementCounter.collectStatements { searchPosts("keyword" to "분류").body("data.content", hasSize<Any>(20)) }

        // Then
        assertThat(many).hasSameSizeAs(one)
        for (statements in listOf(one, many)) {
            val queries = statements.map { it.lowercase().replace("\"", "").replace("public.", "") }
            assertThat(queries).hasSize(5)
            assertThat(queries.count { "from categories" in it }).isEqualTo(1)
            assertThat(queries[0]).contains("from categories", "path", "lower(").doesNotContain("posts")
            assertThat(queries[1]).contains("from posts", "category_id").doesNotContain("categories")
        }
    }

    @Test
    @DisplayName("API 문서에 getSearchPosts가 있고, 검색어가 필수이며, 400 응답이 보인다")
    fun getSearchPosts_apiDocs_showRequiredKeywordAndBadRequest() {
        // When
        val response = jwtTokenProvider.requestAs(null).`when`().get("/v3/api-docs").then()

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("$API_DOCS_PATH.operationId", equalTo("getSearchPosts"))
            .body("$API_DOCS_PATH.parameters.find { it.name == 'keyword' }.required", equalTo(true))
            .body("$API_DOCS_PATH.responses.'400'.content.'application/json'.examples.validation_error.value.status", equalTo(400))
    }

    private fun saveChildCategory(author: User): Category {
        val parent = categoryRepository.saveTestCategory(author, "고유낱말")
        return categoryRepository.saveTestCategory(author, "아래", parent)
    }

    private fun saveOrganizationPost(title: String): UUID =
        savePost(title = title, organizationId = organizationRepository.saveTestOrganization(name = title).id)

    private fun savePost(
        title: String,
        content: String = "본문",
        daysAfter: Long = 0,
        author: User = userRepository.saveTestUser(),
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        organizationId: UUID? = null,
        subtitle: String? = null,
        category: Category? = null,
    ): UUID {
        val post =
            Post(
                title = title,
                content = content,
                author = author,
                status = status,
                organizationId = organizationId,
                subtitle = subtitle,
                category = category,
            )
        post.createdAt = Instant.parse("2026-01-01T00:00:00Z").plus(daysAfter, ChronoUnit.DAYS)
        return postRepository.save(post).id!!
    }

    private fun searchPosts(
        vararg queryParams: Pair<String, Any>,
        viewer: User? = null,
    ): ValidatableResponse = requestSearchPosts(queryParams.toMap(), viewer).statusCode(HttpStatus.OK.value())

    private fun requestSearchPosts(
        queryParams: Map<String, Any>,
        viewer: User? = null,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).queryParams(queryParams).`when`().get("/open-api/search/posts").then()

    companion object {
        private const val API_DOCS_PATH = "paths.'/open-api/search/posts'.get"

        @JvmStatic
        fun invalidRequests(): List<Arguments> =
            listOf(
                arguments("검색어가 없음", emptyMap<String, Any>(), "keyword"),
                arguments("검색어가 공백뿐임", mapOf("keyword" to "   "), "keyword"),
                arguments("검색어가 101자임", mapOf("keyword" to "가".repeat(101)), "keyword"),
                arguments("페이지 크기가 0임", mapOf("keyword" to "postgresql", "size" to 0), "size"),
            )
    }
}
