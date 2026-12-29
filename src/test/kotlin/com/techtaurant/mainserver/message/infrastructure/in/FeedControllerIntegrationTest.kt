package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.entity.Message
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
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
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

    companion object {
        private const val FOLLOWING_FEED_PATH = "/api/feed/following/messages"
    }
}
