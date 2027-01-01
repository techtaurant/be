package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.NotificationRecipients.Companion.NOTIFICATION_RECIPIENTS
import com.techtaurant.mainserver.jooq.tables.PostDraftSettings.Companion.POST_DRAFT_SETTINGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("임시 저장 글을 발행할 때의 규칙 통합 테스트")
class PostDraftPublishIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var userFollowRepository: UserFollowRepository

    @Autowired private lateinit var postRepository: PostRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var dsl: DSLContext

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("3일 전에 저장한 임시 저장 글을 발행하면 작성 시각이 지금이 되고 최신순 목록의 첫 글이 된다")
    fun updatePost_publishOldDraft_becomesLatestPost() {
        // Given
        val draftId = createOldDraft()
        val yesterdayPostId = savePost(PostStatusEnum.PUBLISHED, createdAt = daysAgo(1))
        val publishStartedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)

        // When
        val response = updatePost(draftId, PUBLISH_BODY)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(createdAtOf(draftId)).isAfterOrEqualTo(publishStartedAt)
        val latestPostIds = request(Method.GET, "/open-api/posts?sort=LATEST").path<List<String>>("data.content.id")
        assertThat(latestPostIds).containsExactly(draftId.toString(), yesterdayPostId.toString())
    }

    @Test
    @DisplayName("임시 저장 글을 발행하고 다시 고쳐도 팔로워는 알림을 하나만 받는다")
    fun updatePost_publishDraftAndEdit_notifiesFollowerOnce() {
        // Given
        val follower = saveFollower()
        val draftId = createDraft()

        // When
        val publishResponse = updatePost(draftId, PUBLISH_BODY)
        val editResponse = updatePost(draftId, PUBLISH_BODY + ("title" to "고친 제목"))

        // Then
        assertThat(listOf(publishResponse, editResponse).map { it.statusCode }).containsOnly(200)
        assertThat(countNotificationsOf(follower)).isOne()
    }

    @Test
    @DisplayName("임시 저장 글을 비공개로 발행하면 작성 시각은 지금이 되고 팔로워에게 알리지 않는다")
    fun updatePost_publishOldDraftAsPrivate_updatesCreatedAtWithoutNotification() {
        // Given
        val follower = saveFollower()
        val draftId = createOldDraft()
        val publishStartedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("status" to PostStatusEnum.PRIVATE))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(createdAtOf(draftId)).isAfterOrEqualTo(publishStartedAt)
        assertThat(countNotificationsOf(follower)).isZero()
    }

    @Test
    @DisplayName("비공개 글을 공개로 바꿔도 작성 시각은 그대로다")
    fun updatePost_privateToPublished_keepsCreatedAt() {
        // Given
        val postId = savePost(PostStatusEnum.PRIVATE, createdAt = daysAgo(3))
        val createdAtBefore = createdAtOf(postId)

        // When
        val response = updatePost(postId, mapOf("status" to PostStatusEnum.PUBLISHED))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(createdAtOf(postId)).isEqualTo(createdAtBefore)
    }

    @Test
    @DisplayName("설정을 바꿔 저장한 임시 저장 글을 발행하면 그 글의 발행 설정만 지워진다")
    fun updatePost_publishReplacedDraft_deletesOnlyItsSettings() {
        // Given
        val draftId = createDraft()
        val otherDraftId = createDraft()
        val replaceResponse = request(Method.PUT, "$DRAFTS_PATH/$draftId", mapOf("title" to "바꾼 제목", "tags" to listOf("PostgreSQL")))
        assertThat(replaceResponse.statusCode).isEqualTo(200)

        // When
        val response = updatePost(draftId, PUBLISH_BODY)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POST_DRAFT_SETTINGS.POST_ID)).containsExactly(otherDraftId)
    }

    @Test
    @DisplayName("공개 글과 비공개 글을 임시 저장으로 되돌리면 409를 받고, 이어서 임시 저장 글로 바꿔 저장해도 404를 받아 글이 그대로다")
    fun updatePost_publishedPostToDraft_returnsConflictWithoutChange() {
        // Given
        val postIds = listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).map { status -> savePost(status) }
        val rowsBefore = postAndSettingsRows()

        // When
        val revertErrors =
            postIds.map { postId -> errorOf(updatePost(postId, mapOf("title" to "옛 탭의 제목", "status" to PostStatusEnum.DRAFT))) }
        val replaceErrors = postIds.map { postId -> errorOf(request(Method.PUT, "$DRAFTS_PATH/$postId", mapOf("title" to "옛 탭의 제목"))) }

        // Then
        assertThat(revertErrors).hasSize(2).containsOnly(409 to 2016)
        assertThat(replaceErrors).hasSize(2).containsOnly(404 to 2001)
        assertThat(postAndSettingsRows()).isEqualTo(rowsBefore)
    }

    @Test
    @DisplayName("공개 글과 비공개 글에 상태 없이 빈 제목이나 빈 본문만 보내면 400을 받고 글이 그대로다")
    fun updatePost_blankTitleOrContentOfPublishedPost_returnsBadRequestWithoutChange() {
        // Given
        val postIds = listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).map { status -> savePost(status) }
        val rowsBefore = postAndSettingsRows()

        // When
        val titleErrors = postIds.map { postId -> errorOf(updatePost(postId, mapOf("title" to ""))) }
        val contentErrors = postIds.map { postId -> errorOf(updatePost(postId, mapOf("content" to ""))) }

        // Then
        assertThat(titleErrors).hasSize(2).containsOnly(400 to 2008)
        assertThat(contentErrors).hasSize(2).containsOnly(400 to 2009)
        assertThat(postAndSettingsRows()).isEqualTo(rowsBefore)
    }

    private fun createDraft(): UUID {
        val response = request(Method.POST, DRAFTS_PATH, mapOf("title" to "초안", "content" to "본문"))
        assertThat(response.statusCode).isEqualTo(201)
        return UUID.fromString(response.path("data.id"))
    }

    private fun createOldDraft(): UUID {
        val draftId = createDraft()
        dsl.update(POSTS).set(POSTS.CREATED_AT_UTC, daysAgo(3).atOffset(ZoneOffset.UTC)).where(POSTS.ID.eq(draftId)).execute()
        return draftId
    }

    private fun savePost(
        status: PostStatusEnum,
        createdAt: Instant = Instant.now(),
    ): UUID {
        val post = Post(title = "글", content = "본문", author = author, status = status)
        return postRepository.save(post.apply { this.createdAt = createdAt }).id!!
    }

    private fun saveFollower(): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(follower, author))
        return follower
    }

    private fun updatePost(
        postId: UUID,
        body: Map<String, Any?>,
    ): Response = request(Method.PATCH, "/api/posts/$postId", body)

    private fun request(
        method: Method,
        path: String,
        body: Map<String, Any?>? = null,
    ): Response =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .apply { body?.let(::body) }
            .request(method, path)

    private fun errorOf(response: Response): Pair<Int, Int> = response.statusCode to response.path("status")

    private fun createdAtOf(postId: UUID): Instant =
        dsl.select(POSTS.CREATED_AT_UTC).from(POSTS).where(POSTS.ID.eq(postId)).fetchSingle().value1()!!.toInstant()

    private fun countNotificationsOf(user: User): Int = dsl.fetchCount(NOTIFICATION_RECIPIENTS, NOTIFICATION_RECIPIENTS.USER_ID.eq(user.id))

    private fun postAndSettingsRows(): List<String> =
        listOf(
            dsl.selectFrom(POSTS).orderBy(POSTS.ID).fetch().formatJSON(),
            dsl.selectFrom(POST_DRAFT_SETTINGS).orderBy(POST_DRAFT_SETTINGS.POST_ID).fetch().formatJSON(),
        )

    private fun daysAgo(days: Long): Instant = Instant.now().minus(days, ChronoUnit.DAYS)

    companion object {
        private const val DRAFTS_PATH = "/api/posts/drafts"
        private val PUBLISH_BODY = mapOf("title" to "발행한 제목", "content" to "발행한 본문", "status" to PostStatusEnum.PUBLISHED)
    }
}
