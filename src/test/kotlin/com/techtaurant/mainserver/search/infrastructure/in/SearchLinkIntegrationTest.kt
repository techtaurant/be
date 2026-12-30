package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus

@DisplayName("링크 검색 통합 테스트")
class SearchLinkIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["렌더링", "web.dev/articles", "브라우저"])
    @DisplayName("제목, 정규화한 주소, 설명 중 한 곳에만 검색어가 있어도 링크를 찾는다")
    fun getSearchLinks_keywordInOneField_returnsMatchingLink(keyword: String) {
        // Given
        val link =
            linkRepository.save(
                Link(
                    title = "렌더링 성능 개선",
                    url = "https://web.dev/%61rticles/performance",
                    canonicalUrl = "https://web.dev/articles/performance",
                    summary = "브라우저 동작 원리",
                ),
            )
        saveLink("접근성 안내", "accessibility")

        // When
        val response = searchLinks(keyword)

        // Then
        response
            .body("data.content.id", contains(link.id.toString()))
            .body("data.content.title", contains(link.title))
            .body("data.content.canonicalUrl", contains(link.canonicalUrl))
            .body("data.content[0].excerpt", equalTo(mapOf("text" to link.summary, "isCutAtStart" to false, "isCutAtEnd" to false)))
    }

    @Test
    @DisplayName("주소가 모두 https://로 시작해도 http로 검색하면 제목이나 설명에 http가 있는 링크만 나온다")
    fun getSearchLinks_httpKeyword_excludesSchemeOnlyMatches() {
        // Given
        val byTitle = saveLink("HTTP 입문", "intro")
        val bySummary = saveLink("통신 규약", "protocol", "http 요청과 응답")
        saveLink("캐시 전략", "cache")

        // When
        val response = searchLinks("http")

        // Then
        response.body("data.content.id", contains(byTitle.id.toString(), bySummary.id.toString()))
    }

    @Test
    @DisplayName("연결된 회사가 없는 링크도 검색 결과에 나온다")
    fun getSearchLinks_linkWithoutCompany_returnsLink() {
        // Given
        val link = saveLink("개인 블로그", "blog")

        // When
        val response = searchLinks("블로그")

        // Then
        response.body("data.content.id", contains(link.id.toString()))
    }

    @Test
    @DisplayName("정규화한 주소가 저장되지 않은 링크를 제목으로 찾으면 정규화한 주소를 받는다")
    fun getSearchLinks_missingCanonicalUrl_returnsNormalizedUrl() {
        // Given
        val link = linkRepository.save(Link(title = "백업 안내", url = "http://www.Example.com/backup/?utm_source=feed#top", summary = ""))

        // When
        val response = searchLinks("백업")

        // Then
        response
            .body("data.content.id", contains(link.id.toString()))
            .body("data.content.canonicalUrl", contains("https://example.com/backup"))
    }

    @Test
    @DisplayName("제목이 검색어와 같은 링크는 검색어로 시작하는 글보다 잘 맞고 전체 탭과 링크 목록에서 맨 앞에 나온다")
    fun getSearchSummary_exactLinkTitleAndPostTitlePrefix_returnsLinkAsBestMatch() {
        // Given
        val exact = saveLink("PostgreSQL", "database")
        val prefix = saveLink("PostgreSQL 운영", "operations")
        val post = postRepository.save(Post(title = "PostgreSQL 18 새 기능", content = "본문", author = userRepository.saveTestUser()))

        // When
        val summary = search("/open-api/search", "postgresql")

        // Then
        summary
            .body("data.posts.content.id", contains(post.id.toString()))
            .body("data.bestMatchType", equalTo("LINK"))
            .body("data.links.content.id", contains(exact.id.toString(), prefix.id.toString()))
            .body("data.links.totalCount", equalTo(2))
        val links = summary.extract().jsonPath().getList<Map<String, Any?>>("data.links.content")
        searchLinks("postgresql").body("data.content", equalTo(links))
    }

    @Test
    @DisplayName("검색어에 맞는 링크가 20개여도 1개일 때와 같은 횟수로 DB를 조회한다")
    fun getSearchLinks_twentyMatchingLinks_keepsStatementCount() {
        // Given
        saveLink("쿼리", "query")
        repeat(20) { saveLink("백업 $it", "backup-$it") }

        // When
        val oneLinkStatementCount = sqlStatementCounter.countStatements { searchLinks("쿼리").body("data.content", hasSize<Any>(1)) }
        val twentyLinksStatementCount = sqlStatementCounter.countStatements { searchLinks("백업").body("data.content", hasSize<Any>(20)) }

        // Then
        assertThat(oneLinkStatementCount).isPositive()
        assertThat(twentyLinksStatementCount).isEqualTo(oneLinkStatementCount)
    }

    private fun saveLink(
        title: String,
        path: String,
        summary: String = "요약",
    ): Link {
        val url = "https://example.com/$path"
        return linkRepository.save(Link(title = title, url = url, canonicalUrl = url, summary = summary))
    }

    private fun searchLinks(keyword: String): ValidatableResponse = search("/open-api/search/links", keyword)

    private fun search(
        path: String,
        keyword: String,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(null).queryParam("keyword", keyword).`when`().get(path).then().statusCode(HttpStatus.OK.value())
}
