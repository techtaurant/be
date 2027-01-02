package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("홈 팔로잉 피드 조회 통합 테스트")
class FeedControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationFollowRepository: OrganizationFollowRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val viewer by lazy { userRepository.saveTestUser() }
    private val stranger by lazy { userRepository.saveTestUser() }
    private val followedUser by lazy { userRepository.saveTestUser().also { follow(it) } }
    private val followedOrganization by lazy { organizationRepository.saveTestOrganization("팔로우한 조직").also { follow(it) } }

    @Test
    @DisplayName("팔로우한 사람의 메시지, 링크, 줄 댓글, 블로그 글이 추천 피드와 같은 모양으로 최신순으로 오고, 팔로우하지 않은 사람의 것은 오지 않는다")
    fun getFollowingFeedMessages_followedUser_returnsEveryKind() {
        // Given
        val strangerPost = savePost(stranger)
        val messageId = saveMessage(followedUser, daysAgo = 400, likeCount = 4)
        val linkMessageId = saveMessage(followedUser, MessageKind.LINK, daysAgo = 3, likeCount = 3)
        val lineId = saveMessage(followedUser, MessageKind.LINE, strangerPost, daysAgo = 2, likeCount = 2)
        val postMessageId = saveMessage(followedUser, MessageKind.POST, savePost(followedUser), daysAgo = 1)
        val strangerMessageId = saveMessage(stranger)
        saveMessage(stranger, MessageKind.POST, strangerPost)
        saveMessage(followedUser, MessageKind.POST, savePost(followedUser, status = PostStatusEnum.PRIVATE))
        saveReply(strangerMessageId, followedUser)
        saveReply(messageId, stranger)
        val bannedUser = userRepository.saveTestUser()
        saveReply(messageId, bannedUser)
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        userFollowRepository.save(UserFollow(follower = stranger, following = viewer))
        userFollowRepository.save(UserFollow(follower = followedUser, following = stranger))

        // When
        val page = getFollowingFeed()

        // Then
        val messageIds = listOf(postMessageId, lineId, linkMessageId, messageId)
        assertThat(messageIdsOf(page)).isEqualTo(messageIds)
        assertThat(contentOf(page)).isEqualTo(contentOf(getFeed("/open-api/feed/messages")).filter { messageIdOf(it) in messageIds })
    }

    @Test
    @DisplayName("팔로우한 조직의 이름으로 발행한 글은 쓴 사람을 팔로우하지 않아도 오고, 그 글의 줄 댓글과 쓴 사람의 다른 글은 오지 않는다")
    fun getFollowingFeedMessages_followedOrganization_returnsOnlyOrganizationPosts() {
        // Given
        val organizationPost = savePost(stranger, followedOrganization)
        val postMessageId = saveMessage(stranger, MessageKind.POST, organizationPost)
        saveMessage(userRepository.saveTestUser(), MessageKind.LINE, organizationPost)
        saveMessage(stranger, MessageKind.LINE, organizationPost)
        saveMessage(stranger)
        saveMessage(stranger, MessageKind.POST, savePost(stranger))
        saveMessage(stranger, MessageKind.POST, savePost(stranger, followedOrganization, PostStatusEnum.PRIVATE))
        val otherOrganization = organizationRepository.saveTestOrganization("팔로우하지 않은 조직")
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(otherOrganization, stranger))
        saveMessage(stranger, MessageKind.POST, savePost(stranger, otherOrganization))

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(postMessageId)
    }

    @Test
    @DisplayName("글을 쓴 사람과 그 조직을 모두 팔로우하고 다른 사람도 둘을 팔로우해도 글은 한 번만 온다")
    fun getFollowingFeedMessages_followedAuthorAndOrganization_returnsPostOnce() {
        // Given
        val postMessageId = saveMessage(followedUser, MessageKind.POST, savePost(followedUser, followedOrganization))
        follow(followedUser, follower = stranger)
        follow(followedOrganization, follower = stranger)

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(postMessageId)
    }

    @Test
    @DisplayName("내 메시지, 링크, 줄 댓글과 개인 글은 오지 않고, 팔로우한 조직의 이름으로 발행한 내 글은 온다")
    fun getFollowingFeedMessages_ownMessages_returnsOnlyOrganizationPost() {
        // Given
        val organizationPost = savePost(viewer, followedOrganization)
        val postMessageId = saveMessage(viewer, MessageKind.POST, organizationPost)
        saveMessage(viewer)
        saveMessage(viewer, MessageKind.LINK)
        saveMessage(viewer, MessageKind.LINE, organizationPost)
        saveMessage(viewer, MessageKind.POST, savePost(viewer))

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(postMessageId)
    }

    @Test
    @DisplayName("팔로우한 사람을 차단했으면 그 사람의 메시지도, 팔로우한 조직의 이름으로 발행한 글도 오지 않는다")
    fun getFollowingFeedMessages_bannedFollowedUser_omitsMessages() {
        // Given
        val bannedUser = userRepository.saveTestUser().also { follow(it) }
        val messageId = saveMessage(followedUser)
        saveMessage(bannedUser)
        saveMessage(bannedUser, MessageKind.POST, savePost(bannedUser, followedOrganization))
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(messageId)
    }

    @Test
    @DisplayName("팔로우를 취소하면 다음 조회부터 오지 않고, 팔로우가 하나도 없으면 빈 목록이다")
    fun getFollowingFeedMessages_unfollowed_returnsEmptyPage() {
        // Given
        val messageId = saveMessage(followedUser, daysAgo = 1)
        val postMessageId = saveMessage(stranger, MessageKind.POST, savePost(stranger, followedOrganization))
        saveMessage(viewer)

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(postMessageId, messageId)
        unfollow("/api/users/{id}/follow", followedUser.id!!)
        assertThat(messageIdsOf(getFollowingFeed())).containsExactly(postMessageId)
        unfollow("/api/organizations/{id}/follow", followedOrganization.id!!)
        assertEmptyPage(getFollowingFeed())
    }

    @Test
    @DisplayName("로그인하지 않으면 401을 받는다")
    fun getFollowingFeedMessages_anonymous_returnsUnauthorized() {
        // When & Then
        jwtTokenProvider.requestAs(null).get(FOLLOWING_FEED_PATH).then().statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 101])
    @DisplayName("크기가 1보다 작거나 100보다 크면 400을 받는다")
    fun getFollowingFeedMessages_invalidSize_returnsBadRequest(size: Int) {
        // When & Then
        jwtTokenProvider.requestAs(viewer).queryParam("size", size).get(FOLLOWING_FEED_PATH).then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
    }

    @Test
    @DisplayName("7일 안의 글만 추천순으로 하나씩 끝까지 읽으면 팔로우한 쪽의 글만 한 번씩 오고, 다른 정렬의 커서에는 빈 쪽을 받는다")
    fun getFollowingFeedMessages_postsByLike_returnsEveryPostOnce() {
        // Given
        fun savePostMessage(
            author: User,
            likeCount: Long,
            organization: Organization? = null,
            daysAgo: Long = 0,
        ) = saveMessage(author, MessageKind.POST, savePost(author, organization), daysAgo, likeCount)
        val lowestPostId = savePostMessage(followedUser, likeCount = -1)
        val highestPostId = savePostMessage(stranger, likeCount = 5, followedOrganization)
        val middlePostId = savePostMessage(followedUser, likeCount = 2, followedOrganization)
        savePostMessage(stranger, likeCount = 9)
        savePostMessage(stranger, likeCount = 1)
        savePostMessage(followedUser, likeCount = 4, daysAgo = 8)
        saveMessage(followedUser, likeCount = 3)

        // When
        val filters = arrayOf<Pair<String, Any>>("kinds" to "POST", "sort" to "LIKE", "period" to "WEEK", "size" to 1)
        val pages = mutableListOf(getFollowingFeed(*filters))
        while (pages.last().path("data.hasNext") && pages.size < 5) {
            pages += getFollowingFeed(*filters, "cursor" to pages.last().path<String>("data.nextCursor"))
        }

        // Then
        assertThat(pages.map { messageIdsOf(it) }).containsExactly(listOf(highestPostId), listOf(middlePostId), listOf(lowestPostId))
        assertEmptyPage(getFollowingFeed("cursor" to pages.first().path<String>("data.nextCursor")))
    }

    @ParameterizedTest
    @EnumSource(FeedSortType::class)
    @DisplayName("팔로우가 하나도 없거나 마지막 팔로우를 취소하면 메시지를 조회하지 않고 빈 목록을 받는다")
    fun getFollowingFeedMessages_noFollows_returnsEmptyPageWithoutReadingMessages(sort: FeedSortType) {
        // Given
        fun readsMessages(assertPage: (ExtractableResponse<Response>) -> Unit): Boolean =
            sqlStatementCounter.collectStatements { assertPage(getFollowingFeed("sort" to sort)) }.any { Regex("\\bmessages\\b") in it }
        saveMessage(viewer)
        saveMessage(stranger, MessageKind.POST, savePost(stranger))
        follow(viewer, follower = stranger)

        // When & Then
        assertThat(readsMessages { assertEmptyPage(it) }).isFalse()
        val messageId = saveMessage(followedUser)
        assertThat(readsMessages { assertThat(messageIdsOf(it)).containsExactly(messageId) }).isTrue()
        unfollow("/api/users/{id}/follow", followedUser.id!!)
        assertThat(readsMessages { assertEmptyPage(it) }).isFalse()
    }

    @Test
    @DisplayName("다른 사람의 새 메시지가 많고 팔로우한 조직이나 사람 한쪽의 글이 모두 오래됐어도 그 글을 받고, 7일 안의 글만 고르면 빈 목록이다")
    fun getFollowingFeedMessages_onlyOldMessages_returnsOldMessages() {
        // Given
        val organizationPost = savePost(stranger, followedOrganization)
        val organizationPostId = saveMessage(stranger, MessageKind.POST, organizationPost, daysAgo = 400)
        saveMessage(stranger, MessageKind.LINE, organizationPost, daysAgo = 400)
        saveMessage(stranger, daysAgo = 400)
        val user = userRepository.saveTestUser()
        val userMessageId = saveMessage(user, daysAgo = 401)
        follow(stranger, follower = user)
        follow(followedOrganization, follower = user)
        saveNewStrangerMessages()

        // When & Then
        assertThat(messageIdsOf(getFollowingFeed("size" to 1))).containsExactly(organizationPostId)
        assertEmptyPage(getFollowingFeed("size" to 1, "period" to FeedPeriod.WEEK))
        unfollow("/api/organizations/{id}/follow", followedOrganization.id!!)
        follow(user)
        assertThat(messageIdsOf(getFollowingFeed("size" to 1))).containsExactly(userMessageId)
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @CsvSource(
        "LATEST, ALL,",
        "LATEST, WEEK,",
        "LATEST, ALL, POST",
        "LATEST, WEEK, 'MESSAGE,LINE'",
        "VIEW, ALL,",
        "LIKE, WEEK,",
        "COMMENT, ALL,",
    )
    @DisplayName("팔로우한 쪽의 새 글과 오래된 글 사이에 다른 사람의 메시지가 많아도 하나씩이나 다섯씩 끝까지 읽으면 볼 수 있는 글만 순서대로 한 번씩 온다")
    fun getFollowingFeedMessages_manyStrangerMessagesBetween_returnsEveryMessageOnce(
        sort: FeedSortType,
        period: FeedPeriod,
        kinds: String?,
    ) {
        // Given
        val bannedUser = userRepository.saveTestUser().also { follow(it) }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        follow(stranger, follower = bannedUser)
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val ages = listOf(Duration.ZERO, Duration.ZERO, Duration.ofSeconds(1), Duration.ofDays(3), Duration.ofDays(8))
        val messages = ages.flatMapIndexed { index, age -> saveFollowedMessages(bannedUser, now.minus(age), index % 2L) }
        saveNewStrangerMessages()
        val expectedMessages =
            messages
                .filter { period == FeedPeriod.ALL || it.createdAt > now.minus(Duration.ofDays(7)) }
                .filter { kinds == null || it.kind.name in kinds.split(",") }
        val latestFirst = compareByDescending<SavedMessage> { it.createdAt }.thenByDescending { it.id.toString() }
        val order = if (sort == FeedSortType.LATEST) latestFirst else compareByDescending<SavedMessage> { it.count }.then(latestFirst)

        // When
        val filters = listOfNotNull("sort" to sort, "period" to period, kinds?.let { "kinds" to it.split(",") }).toTypedArray()
        val messageIdsBySize =
            listOf(1, 5).map { size ->
                val pages = mutableListOf(getFollowingFeed(*filters, "size" to size))
                while (pages.last().path("data.hasNext") && pages.size <= messages.size) {
                    pages += getFollowingFeed(*filters, "size" to size, "cursor" to pages.last().path<String>("data.nextCursor"))
                }
                pages.flatMap { messageIdsOf(it) }
            }

        // Then
        val expectedMessageIds = expectedMessages.sortedWith(order).map { it.id }
        assertThat(messageIdsBySize).containsExactly(expectedMessageIds, expectedMessageIds)
    }

    @Test
    @DisplayName("팔로우와 메시지가 늘어도 SQL 수가 같다")
    fun getFollowingFeedMessages_moreFollowsAndMessages_keepsStatementCount() {
        // Given
        val reader = viewer

        // When
        val statementCounts =
            listOf(2, 10).map { expectedMessages ->
                repeat(if (expectedMessages == 2) 1 else 4) {
                    val user = userRepository.saveTestUser()
                    follow(user, follower = reader)
                    saveMessage(user)
                    val organization = organizationRepository.saveTestOrganization("조직 $expectedMessages-$it")
                    follow(organization, follower = reader)
                    saveMessage(stranger, MessageKind.POST, savePost(stranger, organization))
                }
                sqlStatementCounter.countStatements { assertThat(messageIdsOf(getFollowingFeed())).hasSize(expectedMessages) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    private fun follow(
        following: User,
        follower: User = viewer,
    ) {
        userFollowRepository.save(UserFollow(follower = follower, following = following))
    }

    private fun follow(
        organization: Organization,
        follower: User = viewer,
    ) = organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = follower))

    private fun unfollow(
        path: String,
        id: UUID,
    ) {
        jwtTokenProvider.requestAs(viewer).delete(path, id).then().statusCode(HttpStatus.NO_CONTENT.value())
    }

    private fun saveMessage(
        author: User,
        kind: MessageKind = MessageKind.MESSAGE,
        post: Post? = null,
        daysAgo: Long = 0,
        likeCount: Long = 0,
    ): UUID {
        val link = Link(title = "링크", url = "https://example.com/${UUID.randomUUID()}", summary = "요약")
        val message =
            Message(
                kind = kind,
                authorId = author.id!!,
                content = "본문",
                postId = post?.id,
                linkId = if (kind == MessageKind.LINK) linkRepository.save(link).id else null,
                likeCount = likeCount,
                createdAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS),
            )
        return messageRepository.saveRootMessage(message, emptyList()).id!!
    }

    /** 같은 시각에 볼 수 있는 메시지 넷과 볼 수 없는 메시지를 넣고 볼 수 있는 것만 돌려준다. */
    private fun saveFollowedMessages(
        bannedUser: User,
        createdAt: Instant,
        count: Long,
    ): List<SavedMessage> {
        val organizationPost = savePost(stranger, followedOrganization)
        val visibleIds =
            listOf(
                MessageKind.POST to saveMessage(stranger, MessageKind.POST, organizationPost),
                MessageKind.POST to saveMessage(followedUser, MessageKind.POST, savePost(followedUser, followedOrganization)),
                MessageKind.LINE to saveMessage(followedUser, MessageKind.LINE, organizationPost),
                MessageKind.MESSAGE to saveMessage(followedUser),
            )
        val deletedId = saveMessage(followedUser)
        val hiddenIds =
            listOf(
                deletedId,
                saveMessage(stranger, MessageKind.LINE, organizationPost),
                saveMessage(bannedUser),
                saveMessage(bannedUser, MessageKind.POST, savePost(bannedUser, followedOrganization)),
                saveMessage(followedUser, MessageKind.POST, savePost(followedUser, followedOrganization, PostStatusEnum.PRIVATE)),
            )
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", deletedId)
        (visibleIds.map { it.second } + hiddenIds).forEach {
            jdbcTemplate.update(
                "UPDATE messages SET created_at_utc = ?, view_count = ?, like_count = ?, reply_count = ? WHERE id = ?",
                createdAt.atOffset(ZoneOffset.UTC),
                count,
                count,
                count,
                it,
            )
        }
        return visibleIds.map { (kind, id) -> SavedMessage(id, kind, createdAt, count) }
    }

    /** 하루 전에 쓴 다른 사람의 메시지를 한 문장으로 많이 넣는다. */
    private fun saveNewStrangerMessages() {
        jdbcTemplate.update(
            """
            INSERT INTO messages (id, kind, author_id, content, search_text, created_at_utc, updated_at_utc)
            SELECT gen_random_uuid(), 'MESSAGE', ?, '본문', '본문', now() - interval '1 day' - n * interval '1 second', now()
            FROM generate_series(1, 2000) n
            """.trimIndent(),
            stranger.id,
        )
    }

    private fun saveReply(
        messageId: UUID,
        author: User,
    ) {
        messageRepository.saveReply(
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = "답글",
                parentMessageId = messageId,
                rootMessageId = messageId,
                createdAt = Instant.now(),
            ),
        )
    }

    private fun savePost(
        author: User,
        organization: Organization? = null,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): Post = postRepository.save(Post(title = "글", content = "본문", author = author, status = status, organizationId = organization?.id))

    private fun getFollowingFeed(vararg queryParams: Pair<String, Any>): ExtractableResponse<Response> =
        getFeed(FOLLOWING_FEED_PATH, *queryParams)

    private fun getFeed(
        path: String,
        vararg queryParams: Pair<String, Any>,
    ): ExtractableResponse<Response> =
        jwtTokenProvider.requestAs(viewer).queryParams(queryParams.toMap()).get(path).then().statusCode(HttpStatus.OK.value()).extract()

    private fun contentOf(page: ExtractableResponse<Response>): List<Map<String, Any?>> = page.path("data.content")

    private fun messageIdOf(feedMessage: Map<String, Any?>): UUID = UUID.fromString((feedMessage["message"] as Map<*, *>)["id"] as String)

    private fun messageIdsOf(page: ExtractableResponse<Response>): List<UUID> = contentOf(page).map { messageIdOf(it) }

    private fun assertEmptyPage(page: ExtractableResponse<Response>) {
        assertThat(page.path<Map<String, Any?>>("data"))
            .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
    }

    private data class SavedMessage(
        val id: UUID,
        val kind: MessageKind,
        val createdAt: Instant,
        val count: Long,
    )

    companion object {
        private const val FOLLOWING_FEED_PATH = "/api/feed/following/messages"
    }
}
