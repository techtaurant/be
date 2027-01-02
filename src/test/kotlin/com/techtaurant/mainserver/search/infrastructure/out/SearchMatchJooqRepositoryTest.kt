package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.saveTestCategory
import com.techtaurant.mainserver.search.dto.SearchCursor
import com.techtaurant.mainserver.search.dto.SearchKeyword
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("검색어로 글 찾기 통합 테스트")
class SearchMatchJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var searchMatchRepository: SearchMatchRepository

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    private lateinit var author: User

    @BeforeEach
    fun setUpAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("제목이 같은 글, 검색어로 시작하는 글, 가운데에 든 글, 본문에만 든 글 순서로 나온다")
    fun findMatches_differentNameMatches_ordersByNameMatchScore() {
        // Given
        val postIdsByScore = savePostsFromHighestScore()
        savePost(title = "캐시 전략", daysAfter = 5)

        // When
        val found = findPosts("postgresql", limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactlyElementsOf(postIdsByScore)
        assertThat(found.matches.map { it.nameMatchScore }).containsExactly(3, 2, 1, 0)
        assertThat(found.totalCount).isEqualTo(4)
    }

    @Test
    @DisplayName("부제나 카테고리만 맞으면 본문만 맞은 글과 같은 0점이고 제목이 맞은 글 다음에 최신순으로 나온다")
    fun findMatches_nonTitleMatches_orderByLatestWithZeroScore() {
        // Given
        val category = categoryRepository.saveTestCategory(author, "PostgreSQL")
        val title = savePost(title = "처음 쓰는 PostgreSQL", daysAfter = 1)
        val subtitle = savePost(title = "인덱스", subtitle = "PostgreSQL", daysAfter = 2)
        val content = savePost(title = "백업", content = "PostgreSQL", daysAfter = 3)
        val categorized = savePost(title = "복구", category = category, daysAfter = 4)

        // When
        val found = findPosts("postgresql", limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactly(title, categorized, content, subtitle)
        assertThat(found.matches.map { it.nameMatchScore }).containsExactly(1, 0, 0, 0)
        assertThat(found.totalCount).isEqualTo(4)
    }

    @Test
    @DisplayName("점수가 같은 글을 이어 찾으면 최신순이고 겹치거나 빠지는 글이 없다")
    fun findMatches_sameScoreWithCursor_continuesFromLatestWithoutGap() {
        // Given
        val sameTimePostIds = List(2) { savePost(title = "PostgreSQL 백업", daysAfter = 1) }.sortedByDescending { it.toString() }
        val latestPostId = savePost(title = "PostgreSQL 복구", daysAfter = 2)

        // When & Then
        val firstPage = findPosts("postgresql", limit = 2)
        assertThat(firstPage.matches.map { it.id }).containsExactly(latestPostId, sameTimePostIds.first())
        assertThat(firstPage.totalCount).isEqualTo(3)

        val secondPage = findPosts("postgresql", cursor = firstPage.matches.last().toCursor(), limit = 2)
        assertThat(secondPage.matches.map { it.id }).containsExactly(sameTimePostIds.last())
    }

    @Test
    @DisplayName("점수가 다른 글을 하나씩 끝까지 이어 찾아도 한 번에 찾았을 때와 순서가 같다")
    fun findMatches_differentScoresOneByOne_keepsSameOrder() {
        // Given
        val postIdsByScore = savePostsFromHighestScore()

        // When
        val idsAtOnce = findPosts("postgresql", limit = 10).matches.map { it.id }
        var cursor: SearchCursor? = null
        val pages =
            List(postIdsByScore.size + 1) {
                val page = findPosts("postgresql", cursor = cursor, limit = 1).matches
                cursor = page.lastOrNull()?.toCursor() ?: cursor
                page.map { it.id }
            }

        // Then
        assertThat(idsAtOnce).containsExactlyElementsOf(postIdsByScore)
        assertThat(pages).isEqualTo(idsAtOnce.map { listOf(it) } + listOf(emptyList()))
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("100%, 1000", "a_b, axb", "a\\b, ab", "%할인, 할인", "_id, xid", "\\n, n")
    @DisplayName("와일드카드와 역슬래시는 그 글자가 그대로 든 글만 찾고, 그대로 시작하는 제목에만 시작 일치 점수를 준다")
    fun findMatches_wildcardCharacters_matchesLiterally(
        keyword: String,
        similarText: String,
    ) {
        // Given
        val titleStartMatchId = savePost(title = "$keyword 다음에 $similarText", daysAfter = 0)
        val titleMatchId = savePost(title = "$similarText 다음에 $keyword", daysAfter = 1)
        val contentMatchId = savePost(title = "본문 일치", content = "본문에 $keyword 있음", daysAfter = 2)
        savePost(title = "제목에 $similarText 있음", daysAfter = 3)
        savePost(title = "본문 불일치", content = "본문에 $similarText 있음", daysAfter = 4)

        // When
        val found = findPosts(keyword, limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactly(titleStartMatchId, titleMatchId, contentMatchId)
        assertThat(found.matches.map { it.nameMatchScore }).containsExactly(2, 1, 0)
        assertThat(found.totalCount).isEqualTo(3)
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource("100%, 1000", "a_b, axb")
    @DisplayName("부제와 카테고리 경로에서도 퍼센트와 밑줄을 문자 그대로 찾는다")
    fun findMatches_wildcardsInSubtitleAndCategory_matchLiterally(
        keyword: String,
        similarText: String,
    ) {
        // Given
        val subtitle = savePost(title = "부제 일치", subtitle = "내용 $keyword", daysAfter = 1)
        val category = categoryRepository.saveTestCategory(author, "분류 $keyword")
        val categorized = savePost(title = "경로 일치", category = category, daysAfter = 2)
        savePost(title = "부제 불일치", subtitle = "내용 $similarText", daysAfter = 3)
        savePost(title = "경로 불일치", category = categoryRepository.saveTestCategory(author, "분류 $similarText"), daysAfter = 4)

        // When
        val found = findPosts(keyword, limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactly(categorized, subtitle)
        assertThat(found.totalCount).isEqualTo(2)
    }

    @Test
    @DisplayName("한 글자로 찾으면 제목에 든 글만 나오고 본문, 부제, 카테고리에만 든 글은 나오지 않는다")
    fun findMatches_singleCharacter_searchesTitleOnly() {
        // Given
        val titleMatchId = savePost(title = "처음 배우는 C 언어", daysAfter = 1)
        savePost(title = "포인터 입문", content = "C 언어의 포인터를 다룬다", daysAfter = 2)
        savePost(title = "구조체", subtitle = "C 언어 입문", daysAfter = 3)
        savePost(title = "배열", category = categoryRepository.saveTestCategory(author, "C 언어"), daysAfter = 4)

        // When
        val found = findPosts("C", limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactly(titleMatchId)
        assertThat(found.totalCount).isEqualTo(1)
    }

    @Test
    @DisplayName("부제 부분 색인을 쓸 수 있도록 글을 찾는 SQL에 발행 상태를 상수로 넣는다")
    fun findMatches_postSearch_inlinesPublishedStatus() {
        // Given
        savePost(title = "검색 예시", daysAfter = 1)

        // When
        val queries = sqlStatementCounter.collectStatements { findPosts("검색", limit = 10) }

        // Then
        assertThat(queries.filter { "posts" in it }).singleElement().asString().contains("'PUBLISHED'")
    }

    @Test
    @DisplayName("내 비공개 글과 초안, 내가 차단한 사람의 글은 나오지 않고 전체 수에도 들어가지 않지만, 나를 차단한 사람의 글은 나온다")
    fun findMatches_hiddenPosts_areExcludedFromMatchesAndTotalCount() {
        // Given
        val viewer = userRepository.saveTestUser()
        val bannedAuthor = userRepository.saveTestUser()
        val authorWhoBannedViewer = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedAuthor))
        userBanRepository.save(UserBan(user = authorWhoBannedViewer, bannedUser = viewer))
        val visiblePostId = savePost(title = "PostgreSQL 공개 글", daysAfter = 1)
        savePost(title = "PostgreSQL 비공개 글", daysAfter = 2, postAuthor = viewer, status = PostStatusEnum.PRIVATE)
        savePost(title = "PostgreSQL 초안", daysAfter = 3, postAuthor = viewer, status = PostStatusEnum.DRAFT)
        savePost(title = "PostgreSQL 차단한 사람의 글", daysAfter = 4, postAuthor = bannedAuthor)
        val postIdByAuthorWhoBannedViewer = savePost(title = "PostgreSQL 나를 차단한 사람의 글", daysAfter = 5, postAuthor = authorWhoBannedViewer)

        // When
        val found = findPosts("postgresql", viewerId = viewer.id, limit = 10)

        // Then
        assertThat(found.matches.map { it.id }).containsExactly(postIdByAuthorWhoBannedViewer, visiblePostId)
        assertThat(found.totalCount).isEqualTo(2)
    }

    private fun findPosts(
        keyword: String,
        viewerId: UUID? = null,
        cursor: SearchCursor? = null,
        limit: Int,
    ): SearchMatches = searchMatchRepository.findMatches(SearchTargets.post(viewerId), SearchKeyword(keyword), cursor, limit)

    private fun SearchMatch.toCursor(): SearchCursor = SearchCursor(nameMatchScore = nameMatchScore, createdAt = createdAt, id = id)

    // 점수가 높을수록 오래된 글로 저장해, 최신순으로만 정렬하면 순서가 뒤집히게 한다.
    private fun savePostsFromHighestScore(): List<UUID> =
        listOf(
            savePost(title = "PostgreSQL", daysAfter = 1),
            savePost(title = "PostgreSQL 비동기 I/O", daysAfter = 2),
            savePost(title = "처음 쓰는 PostgreSQL", daysAfter = 3),
            savePost(title = "인덱스 튜닝", content = "본문에서 PostgreSQL을 다룬다", daysAfter = 4),
        )

    private fun savePost(
        title: String,
        content: String = "내용",
        daysAfter: Long,
        postAuthor: User = author,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        subtitle: String? = null,
        category: Category? = null,
    ): UUID {
        val post = Post(title = title, content = content, author = postAuthor, status = status, subtitle = subtitle, category = category)
        post.createdAt = Instant.parse("2026-01-01T00:00:00Z").plus(daysAfter, ChronoUnit.DAYS)
        return requireNotNull(postRepository.save(post).id)
    }
}
