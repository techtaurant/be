package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.post.dto.PostCursor
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostDailyStats
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@Transactional
@ActiveProfiles("test")
class PostJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postDailyStatsRepository: PostDailyStatsRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var userA: User
    private lateinit var userB: User
    private lateinit var category: Category

    @BeforeEach
    fun setUpTestData() {
        postDailyStatsRepository.deleteAllInBatch()
        postRepository.deleteAll()
        userBanRepository.deleteAllInBatch()

        userA =
            userRepository.save(
                User(
                    name = "사용자A",
                    email = "a@example.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "user-a-${UUID.randomUUID()}",
                    role = UserRole.USER,
                    profileImageUrl = "https://example.com/a.jpg",
                ),
            )
        userB =
            userRepository.save(
                User(
                    name = "사용자B",
                    email = "b@example.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "user-b-${UUID.randomUUID()}",
                    role = UserRole.USER,
                    profileImageUrl = "https://example.com/b.jpg",
                ),
            )
        category =
            categoryRepository.save(
                Category(
                    user = userA,
                    name = "테스트 카테고리",
                    path = "테스트카테고리",
                    depth = 1,
                ),
            )
    }

    @Test
    @DisplayName("조직 여러 개의 보이는 게시물 수를 한 번에 세고 게시물이 없는 조직은 0으로 돌려준다")
    fun countVisiblePostsByOrganizationIds_multipleOrganizations_returnsCountPerOrganization() {
        // Given
        val organizationId = saveOrganization("첫 조직")
        val otherOrganizationId = saveOrganization("둘째 조직")
        val emptyOrganizationId = saveOrganization("글 없는 조직")
        userBanRepository.save(UserBan(user = userA, bannedUser = userB))
        saveOrganizationPost(organizationId, userA, PostStatusEnum.PUBLISHED)
        saveOrganizationPost(organizationId, userA, PostStatusEnum.PRIVATE)
        saveOrganizationPost(organizationId, userA, PostStatusEnum.DRAFT)
        saveOrganizationPost(organizationId, userB, PostStatusEnum.PUBLISHED)
        saveOrganizationPost(otherOrganizationId, userA, PostStatusEnum.PUBLISHED)

        // When
        val postCounts =
            postRepository.countVisiblePostsByOrganizationIds(
                organizationIds = listOf(organizationId, otherOrganizationId, emptyOrganizationId),
                viewerId = userA.id,
            )

        // Then
        assertThat(postCounts).isEqualTo(mapOf(organizationId to 2L, otherOrganizationId to 1L, emptyOrganizationId to 0L))
    }

    private fun saveOrganization(name: String): UUID = requireNotNull(organizationRepository.saveTestOrganization(name = name).id)

    private fun saveOrganizationPost(
        organizationId: UUID,
        author: User,
        status: PostStatusEnum,
    ) {
        postRepository.save(Post(title = "게시물", content = "내용", author = author, status = status, organizationId = organizationId))
    }

    private fun createPost(
        author: User,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        postCategory: Category? = null,
        viewCount: Long = 0,
        likeCount: Long = 0,
        commentCount: Long = 0,
    ): Post =
        postRepository.save(
            Post(
                title = "게시물",
                content = "내용",
                author = author,
                status = status,
                category = postCategory,
                viewCount = viewCount,
                likeCount = likeCount,
                commentCount = commentCount,
            ),
        )

    private fun createCategory(
        path: String,
        parent: Category? = null,
        organizationId: UUID? = null,
    ): Category =
        categoryRepository.save(
            Category(
                user = userA.takeIf { organizationId == null },
                name = path.substringAfterLast("/"),
                path = path,
                depth = path.split("/").size,
                parent = parent,
                organizationId = organizationId,
            ),
        )

    private fun movePostCreatedAt(
        post: Post,
        daysAgo: Long,
    ): Post {
        val createdAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS)
        post.createdAt = createdAt
        post.updatedAt = createdAt
        return postRepository.saveAndFlush(post)
    }

    private fun createDailyStats(
        post: Post,
        daysAgo: Long,
        viewCount: Long = 0,
        likeCount: Long = 0,
        commentCount: Long = 0,
    ): PostDailyStats =
        postDailyStatsRepository.save(
            PostDailyStats(
                post = post,
                statDate = statDateDaysAgo(daysAgo),
                viewCount = viewCount,
                likeCount = likeCount,
                commentCount = commentCount,
            ),
        )

    private fun statDateDaysAgo(daysAgo: Long): LocalDate = LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo)

    @Nested
    @DisplayName("save 카운터 보존")
    inner class SaveCounterPreservation {
        @Test
        @DisplayName("save는 조회 이후 원자적으로 증가한 조회수/추천수/댓글수를 덮어쓰지 않는다")
        fun save_doesNotOverwriteAtomicallyIncrementedCounters() {
            // given
            val postId = createPost(userA).id!!
            val stalePost = postRepository.findById(postId).orElseThrow()

            postRepository.incrementViewCount(postId)
            postRepository.incrementLikeCount(postId)
            postRepository.incrementCommentCount(postId)

            // when
            stalePost.title = "수정된 제목"
            postRepository.save(stalePost)

            // then
            val reloadedPost = postRepository.findById(postId).orElseThrow()
            assertThat(reloadedPost.title).isEqualTo("수정된 제목")
            assertThat(reloadedPost.viewCount).isEqualTo(1L)
            assertThat(reloadedPost.likeCount).isEqualTo(1L)
            assertThat(reloadedPost.commentCount).isEqualTo(1L)
        }
    }

    @Nested
    @DisplayName("save 태그 동기화")
    inner class SaveTagSynchronization {
        @Test
        @DisplayName("태그가 그대로면 post_tags 행을 다시 쓰지 않는다")
        fun save_withUnchangedTags_doesNotRewritePostTagRows() {
            // given
            val post = createPost(userA).apply { replaceTags(setOf(createTag("kotlin"), createTag("spring"))) }
            postRepository.save(post)
            val tagRowLocationsBeforeSave = fetchPostTagRowLocations(post.id!!)

            // when
            post.title = "수정된 제목"
            postRepository.save(post)

            // then
            assertThat(fetchPostTagRowLocations(post.id!!)).isEqualTo(tagRowLocationsBeforeSave)
        }

        @Test
        @DisplayName("태그가 바뀌면 삭제/추가된 태그만 반영한다")
        fun save_withChangedTags_appliesOnlyDelta() {
            // given
            val keptTag = createTag("kotlin")
            val removedTag = createTag("spring")
            val addedTag = createTag("jooq")
            val post = createPost(userA).apply { replaceTags(setOf(keptTag, removedTag)) }
            postRepository.save(post)
            val keptTagRowLocation = fetchPostTagRowLocation(post.id!!, keptTag.id!!)

            // when
            post.replaceTags(setOf(keptTag, addedTag))
            postRepository.save(post)

            // then
            val reloadedPost = postRepository.findById(post.id!!).orElseThrow()
            assertThat(reloadedPost.tags).extracting("id").containsExactlyInAnyOrder(keptTag.id, addedTag.id)
            assertThat(fetchPostTagRowLocation(post.id!!, keptTag.id!!)).isEqualTo(keptTagRowLocation)
        }
    }

    private fun createTag(name: String): Tag = tagRepository.save(Tag(name))

    /**
     * post_tags 행의 물리적 위치(ctid)를 태그별로 조회한다.
     * 행을 삭제 후 재삽입하면 ctid가 달라지므로, 저장이 태그 행을 그대로 두었는지 판별할 수 있다.
     */
    private fun fetchPostTagRowLocations(postId: UUID): Map<UUID, String> =
        jdbcTemplate.queryForList("SELECT tag_id, ctid::text AS row_location FROM post_tags WHERE post_id = ?", postId)
            .associate { row -> row["tag_id"] as UUID to row["row_location"] as String }

    private fun fetchPostTagRowLocation(
        postId: UUID,
        tagId: UUID,
    ): String = requireNotNull(fetchPostTagRowLocations(postId)[tagId])

    @Nested
    @DisplayName("authorId 필터링")
    inner class AuthorIdFilter {
        @Test
        @DisplayName("authorId 지정 시 해당 작성자의 게시물만 반환한다")
        fun findPostsWithConditions_withAuthorId_returnsOnlyAuthorPosts() {
            // given
            val postByA = createPost(userA)
            createPost(userB)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    authorId = userA.id!!,
                )

            // then
            assertThat(result).hasSize(1)
            assertThat(result[0].id).isEqualTo(postByA.id)
        }

        @Test
        @DisplayName("authorId가 null이면 모든 작성자의 게시물을 반환한다")
        fun findPostsWithConditions_withoutAuthorId_returnsAllPosts() {
            // given
            createPost(userA)
            createPost(userB)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    authorId = null,
                )

            // then
            assertThat(result).hasSize(2)
        }
    }

    @Nested
    @DisplayName("statuses 필터링")
    inner class StatusesFilter {
        @Test
        @DisplayName("statuses가 null이면 PUBLISHED만 반환한다")
        fun findPostsWithConditions_withoutStatuses_returnsPublishedOnly() {
            // given
            val published = createPost(userA, PostStatusEnum.PUBLISHED)
            createPost(userA, PostStatusEnum.DRAFT)
            createPost(userA, PostStatusEnum.PRIVATE)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    statuses = null,
                )

            // then
            assertThat(result).hasSize(1)
            assertThat(result[0].id).isEqualTo(published.id)
        }

        @Test
        @DisplayName("모든 상태를 지정하면 전체 게시물을 반환한다")
        fun findPostsWithConditions_withAllStatuses_returnsAllPosts() {
            // given
            createPost(userA, PostStatusEnum.PUBLISHED)
            createPost(userA, PostStatusEnum.DRAFT)
            createPost(userA, PostStatusEnum.PRIVATE)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    statuses = PostStatusEnum.entries,
                )

            // then
            assertThat(result).hasSize(3)
        }

        @Test
        @DisplayName("PUBLISHED만 지정하면 PUBLISHED 게시물만 반환한다")
        fun findPostsWithConditions_withPublishedOnly_returnsPublishedPosts() {
            // given
            val published = createPost(userA, PostStatusEnum.PUBLISHED)
            createPost(userA, PostStatusEnum.DRAFT)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    statuses = listOf(PostStatusEnum.PUBLISHED),
                )

            // then
            assertThat(result).hasSize(1)
            assertThat(result[0].id).isEqualTo(published.id)
        }
    }

    @Nested
    @DisplayName("categoryId 필터링")
    inner class CategoryIdFilter {
        @Test
        @DisplayName("categoryId 지정 시 해당 카테고리의 게시물만 반환한다")
        fun findPostsWithConditions_withCategoryId_returnsOnlyCategoryPosts() {
            // given
            val categorizedPost = createPost(userA, postCategory = category)
            createPost(userA)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    categoryId = category.id!!,
                )

            // then
            assertThat(result).hasSize(1)
            assertThat(result[0].id).isEqualTo(categorizedPost.id)
        }

        @Test
        @DisplayName("categoryId가 null이면 모든 카테고리의 게시물을 반환한다")
        fun findPostsWithConditions_withoutCategoryId_returnsAllPosts() {
            // given
            createPost(userA, postCategory = category)
            createPost(userA)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    categoryId = null,
                )

            // then
            assertThat(result).hasSize(2)
        }

        @Test
        @DisplayName("조직 카테고리로 거르면 다른 조직과 개인의 같은 경로 글은 빼고 그 조직의 하위 카테고리 글만 반환한다")
        fun findPostsWithConditions_samePathOfOtherOwners_returnsOnlySelectedOwnerPosts() {
            // given
            val organizationId = organizationRepository.saveTestOrganization().id!!
            val otherOrganizationId = organizationRepository.saveTestOrganization(name = "다른 조직").id!!
            val javaCategory = createCategory("java", organizationId = organizationId)
            val springCategory = createCategory("java/spring", parent = javaCategory, organizationId = organizationId)
            val otherJavaCategory = createCategory("java", organizationId = otherOrganizationId)
            val otherSpringCategory = createCategory("java/spring", parent = otherJavaCategory, organizationId = otherOrganizationId)
            val personalSpringCategory = createCategory("java/spring", parent = createCategory("java"))
            val organizationPost = createPost(userA, postCategory = springCategory)
            createPost(userA, postCategory = otherSpringCategory)
            createPost(userA, postCategory = personalSpringCategory)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    categoryId = javaCategory.id!!,
                )

            // then
            assertThat(result).extracting("id").containsExactly(organizationPost.id)
        }

        @Test
        @DisplayName("사용자 글을 카테고리와 기간 추천순으로 조회하면 하위 카테고리 글도 추천 수 순서에 맞게 반환한다")
        fun findPostsWithConditions_likePeriodRankingWithCategoryId_ranksDescendantCategoryPosts() {
            // given
            val javaCategory = createCategory("java")
            val springCategory = createCategory("java/spring", parent = javaCategory)
            val mostLikedSpringPost = createPost(userA, postCategory = springCategory)
            createDailyStats(mostLikedSpringPost, daysAgo = 0, likeCount = 5)
            val javaPost = createPost(userA, postCategory = javaCategory)
            createDailyStats(javaPost, daysAgo = 0, likeCount = 3)
            val leastLikedSpringPost = createPost(userA, postCategory = springCategory)
            createDailyStats(leastLikedSpringPost, daysAgo = 1, likeCount = 1)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.WEEK,
                    sortType = PostSortType.LIKE,
                    authorId = userA.id!!,
                    categoryId = javaCategory.id!!,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                mostLikedSpringPost.id,
                javaPost.id,
                leastLikedSpringPost.id,
            )
        }

        @Test
        @DisplayName("경로에 밑줄이 든 카테고리로 거르면 밑줄 자리만 다른 카테고리의 하위 글은 반환하지 않는다")
        fun findPostsWithConditions_categoryPathWithUnderscore_doesNotMatchAsWildcard() {
            // given
            val underscoreCategory = createCategory("a_b")
            val similarChildCategory = createCategory("axb/c", parent = createCategory("axb"))
            val underscorePost = createPost(userA, postCategory = underscoreCategory)
            createPost(userA, postCategory = similarChildCategory)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    categoryId = underscoreCategory.id!!,
                )

            // then
            assertThat(result).extracting("id").containsExactly(underscorePost.id)
        }
    }

    @Nested
    @DisplayName("복합 필터링")
    inner class CombinedFilter {
        @Test
        @DisplayName("authorId + statuses + categoryId를 함께 적용하면 교집합 결과를 반환한다")
        fun findPostsWithConditions_combinedFilters_returnsIntersection() {
            // given
            val target = createPost(userA, PostStatusEnum.PUBLISHED, category)
            createPost(userA, PostStatusEnum.DRAFT, category)
            createPost(userB, PostStatusEnum.PUBLISHED, category)
            createPost(userA, PostStatusEnum.PUBLISHED)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    authorId = userA.id!!,
                    statuses = listOf(PostStatusEnum.PUBLISHED),
                    categoryId = category.id!!,
                )

            // then
            assertThat(result).hasSize(1)
            assertThat(result[0].id).isEqualTo(target.id)
        }
    }

    @Nested
    @DisplayName("기간 통계 랭킹")
    inner class PeriodStatsRanking {
        @Test
        @DisplayName("댓글순 기간 랭킹은 게시물 작성일이 아니라 기간 내 일별 댓글 집계 합계로 정렬하고 필터링한다")
        fun findPostsWithConditions_commentPeriodRanking_usesRecentDailyStatsInsteadOfPostCreatedAt() {
            // given
            val oldPostWithTodayComments = movePostCreatedAt(createPost(userA), daysAgo = 500)
            createDailyStats(oldPostWithTodayComments, daysAgo = 0, commentCount = 5)

            val oldPostWithRecentComments = movePostCreatedAt(createPost(userA), daysAgo = 400)
            createDailyStats(oldPostWithRecentComments, daysAgo = 3, commentCount = 2)

            val recentPostWithoutStats = createPost(userA)
            val oldPostWithStaleComments = movePostCreatedAt(createPost(userA), daysAgo = 300)
            createDailyStats(oldPostWithStaleComments, daysAgo = 31, commentCount = 99)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.MONTH,
                    sortType = PostSortType.COMMENT,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                oldPostWithTodayComments.id,
                oldPostWithRecentComments.id,
            )
            assertThat(result).extracting("id").doesNotContain(
                recentPostWithoutStats.id,
                oldPostWithStaleComments.id,
            )
        }

        @Test
        @DisplayName("조회순 전체 랭킹도 post 누적값이 아니라 일별 집계 전체 합계로 정렬한다")
        fun findPostsWithConditions_viewAllStatsRanking_usesDailyStatsTotalSum() {
            // given
            val postWithMoreDailyStats = movePostCreatedAt(createPost(userA, viewCount = 1), daysAgo = 500)
            createDailyStats(postWithMoreDailyStats, daysAgo = 100, viewCount = 7)

            val postWithFewerDailyStats = movePostCreatedAt(createPost(userA, viewCount = 100), daysAgo = 400)
            createDailyStats(postWithFewerDailyStats, daysAgo = 1, viewCount = 3)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.VIEW,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                postWithMoreDailyStats.id,
                postWithFewerDailyStats.id,
            )
        }

        @Test
        @DisplayName("조회순 기간 랭킹은 기간 내 일별 조회 집계 합계로 정렬한다")
        fun findPostsWithConditions_viewPeriodRanking_usesRecentDailyStatsSum() {
            // given
            val oldPostWithMoreViews = movePostCreatedAt(createPost(userA, viewCount = 1), daysAgo = 500)
            createDailyStats(oldPostWithMoreViews, daysAgo = 0, viewCount = 7)

            val oldPostWithFewerViews = movePostCreatedAt(createPost(userA, viewCount = 100), daysAgo = 400)
            createDailyStats(oldPostWithFewerViews, daysAgo = 1, viewCount = 3)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.WEEK,
                    sortType = PostSortType.VIEW,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                oldPostWithMoreViews.id,
                oldPostWithFewerViews.id,
            )
        }

        @Test
        @DisplayName("추천순 기간 랭킹은 기간 내 일별 추천 집계 합계로 정렬한다")
        fun findPostsWithConditions_likePeriodRanking_usesRecentDailyStatsSum() {
            // given
            val oldPostWithMoreLikes = movePostCreatedAt(createPost(userA, likeCount = 1), daysAgo = 500)
            createDailyStats(oldPostWithMoreLikes, daysAgo = 0, likeCount = 4)

            val oldPostWithFewerLikes = movePostCreatedAt(createPost(userA, likeCount = 100), daysAgo = 400)
            createDailyStats(oldPostWithFewerLikes, daysAgo = 1, likeCount = 2)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.WEEK,
                    sortType = PostSortType.LIKE,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                oldPostWithMoreLikes.id,
                oldPostWithFewerLikes.id,
            )
        }

        @Test
        @DisplayName("기간 랭킹 커서는 전체 누적값이 아니라 기간 내 일별 집계 합계로 다음 페이지를 조회한다")
        fun findPostsWithConditions_periodRankingCursor_usesRecentDailyStatsSortValue() {
            // given
            val firstPageLastPost = movePostCreatedAt(createPost(userA, commentCount = 1_000), daysAgo = 500)
            createDailyStats(firstPageLastPost, daysAgo = 0, commentCount = 10)

            val secondPageFirstPost = movePostCreatedAt(createPost(userA, commentCount = 999), daysAgo = 400)
            createDailyStats(secondPageFirstPost, daysAgo = 0, commentCount = 5)

            val secondPageSecondPost = movePostCreatedAt(createPost(userA, commentCount = 998), daysAgo = 300)
            createDailyStats(secondPageSecondPost, daysAgo = 0, commentCount = 1)

            val cursor =
                PostCursor(
                    sortValue = 10,
                    createdAt = firstPageLastPost.createdAt,
                    id = firstPageLastPost.id!!,
                    sortType = PostSortType.COMMENT,
                )

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = cursor,
                    size = 10,
                    period = PostPeriod.MONTH,
                    sortType = PostSortType.COMMENT,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                secondPageFirstPost.id,
                secondPageSecondPost.id,
            )
        }

        @Test
        @DisplayName("최신순 기간 필터는 기존처럼 게시물 작성일 기준으로 동작한다")
        fun findPostsWithConditions_latestPeriod_keepsPostCreatedAtFilter() {
            // given
            val recentPost = createPost(userA)
            val oldPost = movePostCreatedAt(createPost(userA), daysAgo = 500)
            createDailyStats(oldPost, daysAgo = 0, commentCount = 5)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.MONTH,
                    sortType = PostSortType.LATEST,
                )

            // then
            assertThat(result).extracting("id").contains(recentPost.id)
            assertThat(result).extracting("id").doesNotContain(oldPost.id)
        }
    }

    @Nested
    @DisplayName("시간 정렬")
    inner class TemporalSortTest {
        private lateinit var olderCreatedRecentlyUpdatedPost: Post
        private lateinit var newerCreatedPost: Post

        // 작성일 순서와 수정일 순서가 서로 반대가 되도록, 먼저 작성된 글을 마지막에 다시 저장한다.
        @BeforeEach
        fun setUpPostsWithDivergingTimestamps() {
            olderCreatedRecentlyUpdatedPost = movePostCreatedAt(createPost(userA), daysAgo = 2)
            newerCreatedPost = movePostCreatedAt(createPost(userA), daysAgo = 1)
            olderCreatedRecentlyUpdatedPost = postRepository.saveAndFlush(olderCreatedRecentlyUpdatedPost)
        }

        @Test
        @DisplayName("최신순은 수정일이 아니라 작성일 내림차순으로 정렬한다")
        fun findPostsWithConditions_latest_ordersByCreatedAtDesc() {
            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                newerCreatedPost.id,
                olderCreatedRecentlyUpdatedPost.id,
            )
        }

        @Test
        @DisplayName("최근 수정순은 수정일 내림차순으로 정렬한다")
        fun findPostsWithConditions_updated_ordersByUpdatedAtDesc() {
            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.UPDATED,
                )

            // then
            assertThat(result).extracting("id").containsExactly(
                olderCreatedRecentlyUpdatedPost.id,
                newerCreatedPost.id,
            )
        }

        @Test
        @DisplayName("최신순 커서는 작성일을 기준으로 다음 페이지를 조회한다")
        fun findPostsWithConditions_latestCursor_continuesByCreatedAt() {
            // given
            val firstPage =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 1,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                )
            val cursor = PostCursor.from(firstPage.single().post, PostSortType.LATEST, firstPage.single().sortValue)

            // when
            val secondPage =
                postRepository.findPostsWithConditions(
                    cursor = cursor,
                    size = 1,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                )

            // then
            assertThat(secondPage).extracting("id").containsExactly(olderCreatedRecentlyUpdatedPost.id)
        }

        @Test
        @DisplayName("최근 수정순 커서는 수정일을 기준으로 다음 페이지를 조회한다")
        fun findPostsWithConditions_updatedCursor_continuesByUpdatedAt() {
            // given
            val firstPage =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 1,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.UPDATED,
                )
            val cursor = PostCursor.from(firstPage.single().post, PostSortType.UPDATED, firstPage.single().sortValue)

            // when
            val secondPage =
                postRepository.findPostsWithConditions(
                    cursor = cursor,
                    size = 1,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.UPDATED,
                )

            // then
            assertThat(secondPage).extracting("id").containsExactly(newerCreatedPost.id)
        }

        @Test
        @DisplayName("최근 수정순 기간 필터도 수정일이 아니라 작성일 기준으로 동작한다")
        fun findPostsWithConditions_updatedPeriod_keepsPostCreatedAtFilter() {
            // given
            val longAgoCreatedPost = movePostCreatedAt(createPost(userA), daysAgo = 500)
            postRepository.saveAndFlush(longAgoCreatedPost)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.MONTH,
                    sortType = PostSortType.UPDATED,
                )

            // then
            assertThat(result).extracting("id").doesNotContain(longAgoCreatedPost.id)
            assertThat(result).extracting("id").contains(olderCreatedRecentlyUpdatedPost.id, newerCreatedPost.id)
        }
    }

    @Nested
    @DisplayName("visibleToUserId 필터링")
    inner class VisibleToUserIdFilter {
        @Test
        @DisplayName("visibleToUserId 지정 시 PUBLISHED + 해당 사용자의 PRIVATE 게시물을 반환한다")
        fun findPostsWithConditions_withVisibleToUserId_returnsPublishedAndOwnPosts() {
            // given
            val publishedByA = createPost(userA, PostStatusEnum.PUBLISHED)
            val draftByA = createPost(userA, PostStatusEnum.DRAFT)
            val privateByA = createPost(userA, PostStatusEnum.PRIVATE)
            val publishedByB = createPost(userB, PostStatusEnum.PUBLISHED)
            createPost(userB, PostStatusEnum.DRAFT)
            createPost(userB, PostStatusEnum.PRIVATE)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    visibleToUserId = userA.id!!,
                )

            // then
            val resultIds = result.map { it.id }.toSet()
            assertThat(resultIds).containsExactlyInAnyOrder(
                publishedByA.id,
                privateByA.id,
                publishedByB.id,
            )
            assertThat(resultIds).doesNotContain(draftByA.id)
        }

        @Test
        @DisplayName("visibleToUserId가 null이면 PUBLISHED만 반환한다")
        fun findPostsWithConditions_withoutVisibleToUserId_returnsPublishedOnly() {
            // given
            val publishedByA = createPost(userA, PostStatusEnum.PUBLISHED)
            createPost(userA, PostStatusEnum.DRAFT)
            createPost(userA, PostStatusEnum.PRIVATE)
            val publishedByB = createPost(userB, PostStatusEnum.PUBLISHED)
            createPost(userB, PostStatusEnum.DRAFT)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    visibleToUserId = null,
                )

            // then
            val resultIds = result.map { it.id }.toSet()
            assertThat(resultIds).containsExactlyInAnyOrder(
                publishedByA.id,
                publishedByB.id,
            )
        }

        @Test
        @DisplayName("visibleToUserId는 statuses보다 우선 적용된다")
        fun findPostsWithConditions_visibleToUserIdOverridesStatuses() {
            // given
            val publishedByA = createPost(userA, PostStatusEnum.PUBLISHED)
            val draftByA = createPost(userA, PostStatusEnum.DRAFT)
            val privateByA = createPost(userA, PostStatusEnum.PRIVATE)
            val publishedByB = createPost(userB, PostStatusEnum.PUBLISHED)
            createPost(userB, PostStatusEnum.DRAFT)

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    statuses = listOf(PostStatusEnum.PUBLISHED),
                    visibleToUserId = userA.id!!,
                )

            // then
            val resultIds = result.map { it.id }.toSet()
            assertThat(resultIds).containsExactlyInAnyOrder(
                publishedByA.id,
                privateByA.id,
                publishedByB.id,
            )
            assertThat(resultIds).doesNotContain(draftByA.id)
        }

        @Test
        @DisplayName("viewerId 지정 시 차단한 작성자의 게시물은 제외한다")
        fun findPostsWithConditions_withViewerId_excludesBannedAuthorPosts() {
            // given
            val visiblePost = createPost(userA, PostStatusEnum.PUBLISHED)
            createPost(userB, PostStatusEnum.PUBLISHED)
            userBanRepository.save(UserBan(user = userA, bannedUser = userB))

            // when
            val result =
                postRepository.findPostsWithConditions(
                    cursor = null,
                    size = 10,
                    period = PostPeriod.ALL,
                    sortType = PostSortType.LATEST,
                    visibleToUserId = userA.id!!,
                    viewerId = userA.id!!,
                )

            // then
            assertThat(result).extracting("id").containsExactly(visiblePost.id)
        }
    }
}
