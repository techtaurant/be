package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.awaitRequestsWaitingForLock
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("메시지와 글의 대표 메시지 조회 기록 통합 테스트")
class MessageViewIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageLikeLogService: MessageLikeLogService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private val viewer by lazy { userRepository.saveTestUser() }
    private val author by lazy { userRepository.saveTestUser() }
    private val company by lazy { saveUser(UserRole.COMPANY) }

    @Test
    @DisplayName("로그인하지 않은 사람과 로그인한 사람이 메시지를 한 번씩 열면 조회 수가 2다")
    fun recordMessageView_anonymousAndLoggedIn_countsBoth() {
        // Given
        val messageId = jdbcTemplate.insertTestMessage(author)

        // When
        val responses = listOf(null, viewer).map { recordMessageView(messageId, it) }

        // Then
        responses.forEach { it.statusCode(HttpStatus.OK.value()) }
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 2L))
    }

    @Test
    @DisplayName("답글에 달린 답글을 열면 맨 위 메시지의 조회 수만 오르고 답글들의 수는 0이다")
    fun recordMessageView_nestedReply_countsRootMessageOnly() {
        // Given
        val messageId = jdbcTemplate.insertTestMessage(author)
        val replyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)
        val nestedReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = replyId, rootMessageId = messageId)

        // When
        val response = recordMessageView(nestedReplyId)

        // Then
        response.statusCode(HttpStatus.OK.value())
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 1L, replyId to 0L, nestedReplyId to 0L))
    }

    @Test
    @DisplayName("지운 메시지와 지운 답글을 열면 410을, 없는 메시지와 내가 차단한 사람의 대화를 열면 404를 받고 조회 수가 오르지 않는다")
    fun recordMessageView_unavailableMessage_returnsErrorWithoutCounting() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val deletedMessageId = jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())
        val messageId = jdbcTemplate.insertTestMessage(author)
        val deletedReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId, deletedAt = Instant.now())
        val bannedUserMessageId = jdbcTemplate.insertTestMessage(bannedUser)
        val replyIdUnderBannedUser = jdbcTemplate.insertTestMessage(author, parentMessageId = bannedUserMessageId)

        // When & Then
        listOf(deletedMessageId, deletedReplyId).forEach { assertRejected(it, MessageStatus.MESSAGE_ALREADY_DELETED) }
        listOf(UUID.randomUUID(), bannedUserMessageId, replyIdUnderBannedUser).forEach {
            assertRejected(it, MessageStatus.MESSAGE_NOT_FOUND)
        }
    }

    @Test
    @DisplayName("메시지를 여는 요청이 앞선 요청을 기다리는 사이에 그 메시지가 지워지면 조회 수가 오르지 않는다")
    fun recordMessageView_deletedWhileWaiting_keepsViewCount() {
        // Given
        val messageId = jdbcTemplate.insertTestMessage(author)

        // When
        requestWhileLocked(messageId, { recordMessageView(messageId) }) {
            jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now()")
        }

        // Then
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 0L))
    }

    @Test
    @DisplayName("글을 열면 글과 그 글의 대표 메시지의 조회 수가 함께 1 오르고, 줄 댓글과 다른 글의 수는 그대로다")
    fun recordPostView_representativeAndLineMessages_countsPostAndRepresentative() {
        // Given
        val post = savePost()
        val otherPost = savePost()
        val messageId = saveMessageOf(post)
        val lineMessageId = saveMessageOf(post, MessageKind.LINE)
        val otherMessageId = saveMessageOf(otherPost)

        // When
        val response = recordPostView(post)

        // Then
        response.statusCode(HttpStatus.OK.value())
        assertThat(findPostViewCounts()).isEqualTo(mapOf(post.id to 1L, otherPost.id to 0L))
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 1L, lineMessageId to 0L, otherMessageId to 0L))
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("대표 메시지가 없거나 지워진 글을 열어도 200을 받고 글의 조회 수만 1 오른다")
    fun recordPostView_representativeMissingOrDeleted_countsPostOnly(hasDeletedMessage: Boolean) {
        // Given
        val post = savePost()
        if (hasDeletedMessage) {
            saveMessageOf(post)
            jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now()")
        }

        // When
        val response = recordPostView(post)

        // Then
        response.statusCode(HttpStatus.OK.value())
        assertThat(findPostViewCounts()).isEqualTo(mapOf(post.id to 1L))
        assertThat(findMessageViewCounts().values).allMatch { it == 0L }
    }

    @Test
    @DisplayName("같은 사람이 대표 메시지와 글을 동시에 여러 번 열어도 연 만큼 모두 센다")
    fun recordView_sameUserConcurrently_countsEveryView() {
        // Given
        val post = savePost()
        val messageId = saveMessageOf(post)
        val openMessage = { recordMessageView(messageId) }
        val openPost = { recordPostView(post) }

        // When
        // 테스트의 연결 풀이 3개라 잠금을 쥔 연결 말고는 요청 두 개까지만 함께 멈출 수 있다.
        val responses = listOf(openMessage, openPost).flatMap { open -> requestWhileLocked(messageId, open, open) }

        // Then
        assertThat(responses.map(::statusCodeOf)).containsOnly(HttpStatus.OK.value())
        assertThat(findPostViewCounts()).isEqualTo(mapOf(post.id to 2L))
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 4L))
    }

    @ParameterizedTest
    @CsvSource("false,false", "false,true", "true,false", "true,true")
    @DisplayName("글을 여는 것과 글이나 글을 쓴 회사 계정을 지우는 것이 겹쳐도 지워지고, 먼저 연 사람은 200을, 늦게 연 사람은 없는 글이라는 답을 받는다")
    fun recordPostView_whilePostIsDeleted_finishesBoth(
        isCompanyDeleted: Boolean,
        isDeletedFirst: Boolean,
    ) {
        // Given
        val post = savePost(author = company)
        val messageId = saveMessageOf(post)
        val viewPost = { recordPostView(post) }
        val deletePost = { if (isCompanyDeleted) deleteCompany() else deletePost(post) }

        // When
        val statusCodes =
            requestWhileLocked(messageId, *(if (isDeletedFirst) arrayOf(deletePost, viewPost) else arrayOf(viewPost, deletePost)))
                .map(::statusCodeOf)

        // Then
        val (viewStatusCode, deleteStatusCode) = if (isDeletedFirst) statusCodes.reversed() else statusCodes
        assertThat(deleteStatusCode).isEqualTo(HttpStatus.NO_CONTENT.value())
        assertThat(viewStatusCode)
            .isIn(if (isDeletedFirst) listOf(HttpStatus.NOT_FOUND.value(), HttpStatus.GONE.value()) else listOf(HttpStatus.OK.value()))
        assertThat(findPostViewCounts()).isEmpty()
    }

    @Test
    @DisplayName("회사가 자기가 추천한 글을 여는 중에 그 회사 계정을 지워도 둘 다 성공한다")
    fun recordPostView_whileViewingCompanyIsDeleted_finishesBoth() {
        // Given
        val post = savePost()
        val messageId = saveMessageOf(post)
        messageLikeLogService.recordLike(messageId, company.id!!, LikeStatus.LIKE)

        // When
        val responses = requestWhileLocked(messageId, { recordPostView(post, company) }, { deleteCompany() })

        // Then
        assertThat(responses.map(::statusCodeOf)).containsExactly(HttpStatus.OK.value(), HttpStatus.NO_CONTENT.value())
        assertThat(findPostViewCounts()).isEqualTo(mapOf(post.id to 1L))
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 1L))
    }

    @Test
    @DisplayName("대표 메시지를 잠근 뒤 글을 고치는 요청이 끝나기 전에 글을 열어도 둘 다 성공한다")
    fun recordPostView_whileMessageThenPostIsUpdated_finishesBoth() {
        // Given
        val post = savePost()
        val messageId = saveMessageOf(post)

        // When
        val responses =
            requestWhileLocked(messageId, { recordPostView(post) }) {
                jdbcTemplate.update("UPDATE posts SET comment_count = comment_count + 1")
            }

        // Then
        assertThat(responses.map(::statusCodeOf)).containsExactly(HttpStatus.OK.value())
        assertThat(findPostViewCounts()).isEqualTo(mapOf(post.id to 1L))
        assertThat(findMessageViewCounts()).isEqualTo(mapOf(messageId to 1L))
    }

    private fun saveUser(role: UserRole): User =
        userRepository.save(
            User(
                name = "계정-${UUID.randomUUID()}",
                email = "account-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.SYSTEM,
                identifier = "account-${UUID.randomUUID()}",
                role = role,
                profileImageUrl = "https://example.com/profile.png",
            ),
        )

    private fun savePost(author: User = this.author): Post = postRepository.save(Post(title = "글", content = "본문", author = author))

    private fun saveMessageOf(
        post: Post,
        kind: MessageKind = MessageKind.POST,
    ): UUID = messageRepository.saveTestRoomMessage(emptyList(), post.author, "본문", post.createdAt, kind, post.id)

    private fun recordMessageView(
        messageId: UUID,
        viewer: User? = this.viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).post("/open-api/messages/{messageId}/view-logs", messageId).then()

    private fun recordPostView(
        post: Post,
        viewer: User? = this.viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).post("/open-api/posts/{postId}/view-logs", post.id).then()

    private fun deletePost(post: Post): ValidatableResponse =
        jwtTokenProvider.requestAs(post.author).delete("/api/posts/{postId}", post.id).then()

    private fun deleteCompany(): ValidatableResponse =
        jwtTokenProvider.requestAs(saveUser(UserRole.ADMIN)).delete("/admin/companies/{companyUserId}", company.id).then()

    // 메시지를 잡아 둔 채 요청을 하나씩 보내고, 앞 요청이 멈추거나 끝난 것을 본 뒤에 다음 요청을 보내 요청끼리 반드시 겹치게 한다.
    // 공용 풀은 CPU가 적으면 멈춘 요청들로 가득 차 다음 요청을 보내지 못하므로 요청마다 스레드를 쓴다.
    private fun requestWhileLocked(
        messageId: UUID,
        vararg requests: () -> ValidatableResponse,
        changeBeforeCommit: () -> Unit = {},
    ): List<ValidatableResponse> {
        val sentRequests = mutableListOf<CompletableFuture<ValidatableResponse>>()
        TransactionTemplate(transactionManager).executeWithoutResult {
            jdbcTemplate.queryForList("SELECT id FROM messages WHERE id = ? FOR UPDATE", messageId)
            requests.forEach { request ->
                sentRequests += CompletableFuture.supplyAsync(request) { Thread(it).start() }
                jdbcTemplate.awaitRequestsWaitingForLock(sentRequests)
            }
            changeBeforeCommit()
        }
        return sentRequests.map { it.get(30, TimeUnit.SECONDS) }
    }

    private fun findMessageViewCounts(): Map<UUID, Long> = findViewCounts("messages")

    private fun findPostViewCounts(): Map<UUID, Long> = findViewCounts("posts")

    private fun findViewCounts(table: String): Map<UUID, Long> =
        jdbcTemplate.query("SELECT id, view_count FROM $table") { row, _ ->
            row.getObject("id", UUID::class.java) to row.getLong("view_count")
        }.toMap()

    private fun statusCodeOf(response: ValidatableResponse): Int = response.extract().statusCode()

    private fun assertRejected(
        messageId: UUID,
        status: MessageStatus,
    ) {
        recordMessageView(messageId)
            .statusCode(status.getHttpStatusCode())
            .body("status", equalTo(status.getCustomStatusCode()))
        assertThat(findMessageViewCounts().values).containsOnly(0L)
    }
}
