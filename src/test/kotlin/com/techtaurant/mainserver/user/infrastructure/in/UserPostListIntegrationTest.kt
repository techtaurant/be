package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostDailyStats
import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.entity.PostPublishTarget.ORGANIZATION
import com.techtaurant.mainserver.post.entity.PostPublishTarget.PERSONAL
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.enums.PostStatusEnum.DRAFT
import com.techtaurant.mainserver.post.enums.PostStatusEnum.PRIVATE
import com.techtaurant.mainserver.post.enums.PostStatusEnum.PUBLISHED
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostDailyStatsRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.time.ZoneOffset

private const val MAX_PAGE_COUNT = 20

@DisplayName("개인 글과 조직 글로 나눈 사용자 글 목록 통합 테스트")
class UserPostListIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var postDailyStatsRepository: PostDailyStatsRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private lateinit var user: User
    private lateinit var otherAuthor: User
    private lateinit var organization: Organization

    @BeforeEach
    fun saveUsersAndOrganization() {
        user = userRepository.saveTestUser()
        otherAuthor = userRepository.saveTestUser()
        organization = organizationRepository.saveTestOrganization()
    }

    @Test
    @DisplayName("PERSONAL은 이 사람의 개인 글을, ORGANIZATION은 이 사람이 쓰거나 함께 쓴 조직 글을, 생략하면 이 사람이 쓴 글을 모두 준다")
    fun getPostsByUserId_eachPublishTarget_returnsPostsOfThatTarget() {
        // Given
        val otherCoauthor = userRepository.saveTestUser()
        val otherOrganization = organizationRepository.saveTestOrganization("다른 조직")
        savePost("개인 글", user, coauthors = listOf(otherAuthor, otherCoauthor))
        savePost("조직 글", user, organization, coauthors = listOf(otherAuthor, otherCoauthor))
        savePost("함께 쓴 조직 글", otherAuthor, otherOrganization, coauthors = listOf(user, otherCoauthor))
        savePost("남이 쓴 조직 글", otherAuthor, organization, coauthors = listOf(otherCoauthor))

        // When
        val personalTitles = readPostTitles(viewer = null, PERSONAL)
        val organizationTitles = readPostTitles(viewer = null, ORGANIZATION)
        val allTitles = readPostTitles(viewer = null, publishTarget = null)

        // Then
        assertAll(
            { assertThat(personalTitles).containsExactly("개인 글") },
            { assertThat(organizationTitles).containsExactly("함께 쓴 조직 글", "조직 글") },
            { assertThat(allTitles).containsExactly("조직 글", "개인 글") },
        )
    }

    @Test
    @DisplayName("남의 개인 글에 공동 저자인 것은 PERSONAL과 ORGANIZATION 어디에도 없다")
    fun getPostsByUserId_coauthoredPersonalPost_isInNeitherTarget() {
        // Given
        savePost("함께 쓴 개인 글", otherAuthor, coauthors = listOf(user))

        // When
        val titles = PostPublishTarget.entries.flatMap { readPostTitles(user, it) }

        // Then
        assertThat(titles).isEmpty()
    }

    @Test
    @DisplayName("비공개인 개인 글과 조직 글은 본인에게 나뉘어 보이고 다른 사람에게는 보이지 않는다")
    fun getPostsByUserId_privatePosts_areVisibleOnlyToAuthor() {
        // Given
        savePost("비공개 개인 글", user, status = PRIVATE)
        savePost("비공개 조직 글", user, organization, PRIVATE)

        // When
        val ownTitles = PostPublishTarget.entries.associateWith { readPostTitles(user, it) }
        val titlesOfOthers =
            listOf(otherAuthor, null).flatMap {
                    viewer ->
                PostPublishTarget.entries.flatMap { readPostTitles(viewer, it) }
            }

        // Then
        assertAll(
            { assertThat(ownTitles).isEqualTo(mapOf(PERSONAL to listOf("비공개 개인 글"), ORGANIZATION to listOf("비공개 조직 글"))) },
            { assertThat(titlesOfOthers).isEmpty() },
        )
    }

    @Test
    @DisplayName("남의 비공개 조직 글에 공동 저자인 것은 본인이 봐도 ORGANIZATION에 없다")
    fun getPostsByUserId_coauthoredPrivateOrganizationPost_isHiddenFromCoauthor() {
        // Given
        savePost("함께 쓴 비공개 조직 글", otherAuthor, organization, PRIVATE, coauthors = listOf(user))

        // When
        val titles = readPostTitles(user, ORGANIZATION)

        // Then
        assertThat(titles).isEmpty()
    }

    @Test
    @DisplayName("보는 사람이 차단한 사람이 쓴 조직 글은 이 사람이 공동 저자여도 ORGANIZATION에 없다")
    fun getPostsByUserId_coauthoredPostOfBannedAuthor_isHiddenFromViewer() {
        // Given
        savePost("차단한 사람이 쓴 조직 글", otherAuthor, organization, coauthors = listOf(user))
        val viewer = saveViewerWhoBanned(otherAuthor)

        // When
        val titles = readPostTitles(viewer, ORGANIZATION)

        // Then
        assertThat(titles).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(names = ["LATEST", "VIEW"])
    @DisplayName("PERSONAL과 카테고리를 함께 주고 하나씩 끝까지 넘기면 그 카테고리의 개인 글이 겹치거나 빠지지 않고 온다")
    fun getPostsByUserId_personalWithCategoryAndCursor_returnsEachPostOnce(sort: PostSortType) {
        // Given
        val category = categoryRepository.save(Category(user = user, name = "java", path = "java", depth = 1))
        val otherCategory = categoryRepository.save(Category(user = user, name = "kotlin", path = "kotlin", depth = 1))
        val posts =
            listOf(
                savePost("첫 글", user, category = category),
                savePost("첫 조직 글", user, organization, category = category),
                savePost("둘째 글", user, category = category),
                savePost("다른 카테고리 글", user, category = otherCategory),
                savePost("둘째 조직 글", user, organization, category = category),
                savePost("셋째 글", user, category = category),
            )
        postDailyStatsRepository.saveAll(posts.map { PostDailyStats(post = it, statDate = LocalDate.now(ZoneOffset.UTC), viewCount = 1) })

        // When
        val titles = readPostTitles(viewer = null, PERSONAL, "categoryId" to category.id!!, "sort" to sort)

        // Then
        assertThat(titles).containsExactly("셋째 글", "둘째 글", "첫 글")
    }

    @Test
    @DisplayName("프로필의 개인 글 수와 조직 글 수는 같은 사람이 끝까지 넘겨 센 글의 개수와 같다")
    fun getUserProfile_postCounts_matchPostListOfSameViewer() {
        // Given
        savePostsOfEverySituation()
        val viewers = saveEveryKindOfViewer()

        // When
        val profilePostCounts = viewers.mapValues { (_, viewer) -> readProfilePostCounts(viewer) }
        val listedPostCounts =
            viewers.mapValues { (_, viewer) -> PostPublishTarget.entries.associateWith { readPostTitles(viewer, it).size } }

        // Then
        val expectedPostCounts =
            mapOf(
                "로그인하지 않은 사람" to mapOf(PERSONAL to 1, ORGANIZATION to 2),
                "본인" to mapOf(PERSONAL to 2, ORGANIZATION to 3),
                "다른 사람" to mapOf(PERSONAL to 1, ORGANIZATION to 2),
                "함께 쓴 글의 작성자" to mapOf(PERSONAL to 1, ORGANIZATION to 3),
                "이 사람을 차단한 사람" to mapOf(PERSONAL to 0, ORGANIZATION to 1),
                "함께 쓴 글의 작성자를 차단한 사람" to mapOf(PERSONAL to 1, ORGANIZATION to 1),
            )
        assertAll(
            { assertThat(profilePostCounts).isEqualTo(listedPostCounts) },
            { assertThat(profilePostCounts).isEqualTo(expectedPostCounts) },
        )
    }

    @Test
    @DisplayName("publishTarget을 생략하면 이 사람이 쓴 글만 주고, 비공개 글은 본인에게만, 차단한 사람에게는 아무 글도 주지 않는다")
    fun getPostsByUserId_withoutPublishTarget_returnsOwnPostsVisibleToViewer() {
        // Given
        savePostsOfEverySituation()

        // When
        val titlesByViewer = saveEveryKindOfViewer().mapValues { (_, viewer) -> readPostTitles(viewer, publishTarget = null) }

        // Then
        val publishedTitles = listOf("조직 글", "개인 글")
        assertThat(titlesByViewer).isEqualTo(
            mapOf(
                "로그인하지 않은 사람" to publishedTitles,
                "본인" to listOf("비공개 조직 글", "조직 글", "비공개 개인 글", "개인 글"),
                "다른 사람" to publishedTitles,
                "함께 쓴 글의 작성자" to publishedTitles,
                "이 사람을 차단한 사람" to emptyList(),
                "함께 쓴 글의 작성자를 차단한 사람" to publishedTitles,
            ),
        )
    }

    @Test
    @DisplayName("개인 글 수와 조직 글 수를 조회 한 번으로 세고, 글이 없는 쪽은 0이다")
    fun countVisiblePostsByUserId_countsBothTargetsWithOneStatement() {
        // Given
        repeat(2) { savePost("조직 글", user, organization) }
        lateinit var postCounts: Map<PostPublishTarget, Long>

        // When
        val statementCount =
            sqlStatementCounter.countStatements { postCounts = postRepository.countVisiblePostsByUserId(user.id!!, viewerId = null) }

        // Then
        assertAll(
            { assertThat(statementCount).isEqualTo(1) },
            { assertThat(postCounts).isEqualTo(mapOf(PERSONAL to 0L, ORGANIZATION to 2L)) },
        )
    }

    private fun savePostsOfEverySituation() {
        savePost("개인 글", user, coauthors = listOf(otherAuthor))
        savePost("비공개 개인 글", user, status = PRIVATE)
        savePost("임시 개인 글", user, status = DRAFT)
        savePost("조직 글", user, organization, coauthors = listOf(otherAuthor, userRepository.saveTestUser()))
        savePost("비공개 조직 글", user, organization, PRIVATE)
        savePost("임시 조직 글", user, organization, DRAFT)
        savePost("함께 쓴 개인 글", otherAuthor, coauthors = listOf(user))
        savePost("함께 쓴 조직 글", otherAuthor, organization, coauthors = listOf(user, userRepository.saveTestUser()))
        savePost("함께 쓴 비공개 조직 글", otherAuthor, organization, PRIVATE, coauthors = listOf(user))
        savePost("함께 쓴 임시 조직 글", otherAuthor, organization, DRAFT, coauthors = listOf(user))
        savePost("남이 쓴 조직 글", otherAuthor, organization)
    }

    private fun saveEveryKindOfViewer(): Map<String, User?> =
        mapOf(
            "로그인하지 않은 사람" to null,
            "본인" to user,
            "다른 사람" to userRepository.saveTestUser(),
            "함께 쓴 글의 작성자" to otherAuthor,
            "이 사람을 차단한 사람" to saveViewerWhoBanned(user),
            "함께 쓴 글의 작성자를 차단한 사람" to saveViewerWhoBanned(otherAuthor),
        )

    private fun saveViewerWhoBanned(bannedUser: User): User {
        val viewer = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        return viewer
    }

    private fun savePost(
        title: String,
        author: User,
        organization: Organization? = null,
        status: PostStatusEnum = PUBLISHED,
        category: Category? = null,
        coauthors: List<User> = emptyList(),
    ): Post {
        val post =
            postRepository.save(
                Post(
                    title = title,
                    content = "본문",
                    author = author,
                    category = category,
                    status = status,
                    organizationId = organization?.id,
                ),
            )
        postCoauthorRepository.saveCoauthors(post.id!!, coauthors.map { it.id!! })
        return post
    }

    private fun readPostTitles(
        viewer: User?,
        publishTarget: PostPublishTarget?,
        vararg queryParams: Pair<String, Any>,
    ): List<String> {
        val titles = mutableListOf<String>()
        var cursor: String? = null
        repeat(MAX_PAGE_COUNT) {
            val pageParams = listOfNotNull("size" to 1, publishTarget?.let { "publishTarget" to it }, cursor?.let { "cursor" to it })
            val page = readJson("/open-api/users/${user.id}/posts", viewer, pageParams + queryParams)
            titles += page.getList<String>("data.content.title")
            cursor = page.getString("data.nextCursor") ?: return titles
        }
        error("글 목록이 $MAX_PAGE_COUNT 쪽 안에 끝나지 않습니다: $titles")
    }

    private fun readProfilePostCounts(viewer: User?): Map<PostPublishTarget, Int> {
        val profile = readJson("/open-api/users/${user.id}", viewer)
        return mapOf(PERSONAL to profile.getInt("data.personalPostCount"), ORGANIZATION to profile.getInt("data.organizationPostCount"))
    }

    private fun readJson(
        path: String,
        viewer: User?,
        queryParams: List<Pair<String, Any>> = emptyList(),
    ): JsonPath =
        jwtTokenProvider.requestAs(viewer)
            .queryParams(queryParams.toMap())
            .get(path)
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .jsonPath()
}
