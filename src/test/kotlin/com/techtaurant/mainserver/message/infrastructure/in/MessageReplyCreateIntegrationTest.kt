package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("답글 작성 통합 테스트")
class MessageReplyCreateIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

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

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val author by lazy { userRepository.saveTestUser() }
    private val replier by lazy { userRepository.saveTestUser() }
    private val messageId by lazy { jdbcTemplate.insertTestMessage(author) }

    @Test
    @DisplayName("답글에 답글을 이어 달면 모두 같은 대화에 모이고, 위에 있는 메시지마다 아래 답글 전체의 수가 오른다")
    fun createMessageReply_threeLevels_countsEveryDescendantInSameConversation() {
        // Given
        val siblingReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)

        // When
        val replyIds = mutableListOf<UUID>()
        repeat(3) { depth ->
            val parentMessageId = replyIds.lastOrNull() ?: messageId
            createReply(parentMessageId, content = " 답글\n$depth ")
                .statusCode(HttpStatus.CREATED.value())
                .body("data.kind", equalTo("REPLY"))
                .body("data.author.id", equalTo(replier.id.toString()))
                .body("data.content", equalTo("답글\n$depth"))
                .body("data.replyCount", equalTo(0))
                .body("data.parentMessageId", equalTo(parentMessageId.toString()))
                .body("data.rootMessageId", equalTo(messageId.toString()))
                .also { replyIds += UUID.fromString(it.extract().path("data.id")) }
        }

        // Then
        assertThat((listOf(messageId) + replyIds).map { replyCountOf(it) }).containsExactly(3, 2, 1, 0)
        assertThat(replyCountOf(siblingReplyId)).isZero()
    }

    @Test
    @DisplayName("답글에 단 답글에만 부모를 쓴 사람이 오고, 맨 위 메시지와 거기에 바로 단 답글에는 null이 온다")
    fun createMessageReply_parentIsReply_returnsParentAuthor() {
        // When
        val reply = createReply(messageId).statusCode(HttpStatus.CREATED.value()).extract().path<Map<String, Any?>>("data")
        val nestedReply =
            createReply(UUID.fromString(reply["id"].toString()), user = author)
                .statusCode(HttpStatus.CREATED.value()).extract().path<Map<String, Any?>>("data")

        // Then
        assertThat(nestedReply).containsEntry("parentAuthor", reply["author"])
        assertThat(reply).containsEntry("parentAuthor", null)
        assertThat(getMessage(messageId).extract().path<Map<String, Any?>>("data")).containsEntry("parentAuthor", null)
    }

    @Test
    @DisplayName("답글 하나에 답글 10개를 동시에 달면 모두 달리고, 그 답글과 맨 위 메시지의 답글 수가 모두 10이다")
    fun createMessageReply_tenConcurrentReplies_countsAll() {
        // Given
        val parentReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)
        val executor = Executors.newFixedThreadPool(10)

        // When
        val httpStatuses =
            try {
                List(10) { CompletableFuture.supplyAsync({ createReply(parentReplyId).extract().statusCode() }, executor) }
                    .map { it.get(30, TimeUnit.SECONDS) }
            } finally {
                executor.shutdownNow()
            }

        // Then
        assertThat(httpStatuses).hasSize(10).containsOnly(HttpStatus.CREATED.value())
        assertThat(listOf(messageId, parentReplyId).map { replyCountOf(it) }).containsExactly(10, 10)
    }

    @Test
    @DisplayName("지운 메시지나 지운 답글에는 410을, 없는 메시지나 내가 차단한 사람의 메시지에는 404를 받고 답글이 달리지 않는다")
    fun createMessageReply_unavailableMessage_returnsGoneOrNotFound() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = replier, bannedUser = bannedUser))
        val deletedMessageId = jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())
        val deletedReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId, deletedAt = Instant.now())
        val bannedUserMessageId = jdbcTemplate.insertTestMessage(bannedUser)

        // When & Then
        listOf(deletedMessageId, deletedReplyId).forEach { assertRejected(createReply(it), MessageStatus.MESSAGE_ALREADY_DELETED) }
        listOf(UUID.randomUUID(), bannedUserMessageId).forEach { assertRejected(createReply(it), MessageStatus.MESSAGE_NOT_FOUND) }
        assertThat(replyCountOf(messageId)).isZero()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("답글을 다는 사이에 맨 위 메시지나 답할 답글이 지워지면 410을 받고, 답글도 답글 수도 남지 않는다")
    fun createMessageReply_deletedWhileWriting_returnsGone(isRootDeleted: Boolean) {
        // Given
        val parentReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)
        val deletedMessageId = if (isRootDeleted) messageId else parentReplyId

        // When
        val replyRequest =
            TransactionTemplate(transactionManager).execute {
                jdbcTemplate.queryForList("SELECT id FROM messages WHERE id = ? FOR UPDATE", messageId)
                jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", deletedMessageId)
                CompletableFuture.supplyAsync { createReply(parentReplyId) }
                    .also { awaitWaitingForThisTransactionOrDone(it) }
            }!!

        // Then
        assertRejected(replyRequest.get(10, TimeUnit.SECONDS), MessageStatus.MESSAGE_ALREADY_DELETED)
        assertThat(jdbcTemplate.queryForList("SELECT reply_count FROM messages", Int::class.java)).containsExactly(0, 0)
    }

    @Test
    @DisplayName("공백만 보내면 내용을 입력하라는 400을, 공백까지 2,001자를 보내면 400을 받고 답글이 달리지 않는다")
    fun createMessageReply_blankOrTooLongContent_returnsBadRequest() {
        assertRejected(createReply(messageId, content = " \n\t "), MessageStatus.MESSAGE_CONTENT_REQUIRED)
        assertRejected(createReply(messageId, content = "가".repeat(2_000) + " "), DefaultStatus.BAD_REQUEST)
    }

    @Test
    @DisplayName("로그인하지 않으면 401을, 탈퇴한 사용자의 토큰이면 404를 받고 답글이 달리지 않는다")
    fun createMessageReply_anonymousOrWithdrawnUser_returnsUnauthorizedOrNotFound() {
        // Given
        val withdrawnUser = userRepository.saveTestUser()
        userRepository.delete(withdrawnUser)

        // When & Then
        assertRejected(createReply(messageId, user = null), JwtStatus.AUTHENTICATION_REQUIRED)
        assertRejected(createReply(messageId, user = withdrawnUser), UserStatus.USER_NOT_FOUND)
    }

    @Test
    @DisplayName("거부할 이유가 겹치면 사용자, 내용, 메시지, 차단한 사람의 언급 순서로 먼저 걸린 이유를 받는다")
    fun createMessageReply_severalReasons_returnsFirstReason() {
        // Given
        val bannedUser = userRepository.saveTestUser(handle = "banned")
        userBanRepository.save(UserBan(user = replier, bannedUser = bannedUser))
        val withdrawnUser = userRepository.saveTestUser()
        userRepository.delete(withdrawnUser)
        val deletedMessageId = jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())

        // When & Then
        assertRejected(createReply(deletedMessageId, content = " ", user = withdrawnUser), UserStatus.USER_NOT_FOUND)
        assertRejected(createReply(deletedMessageId, content = " "), MessageStatus.MESSAGE_CONTENT_REQUIRED)
        assertRejected(createReply(deletedMessageId, content = "@banned"), MessageStatus.MESSAGE_ALREADY_DELETED)
        assertRejected(createReply(messageId, content = "@banned"), MessageStatus.MESSAGE_MENTION_NOT_ALLOWED)
    }

    @Test
    @DisplayName("답글이 섞인 메시지를 조립하면 답글마다 자기 부모를 쓴 사람이 오고, 메시지가 늘어도 SQL 수가 같다")
    fun assemble_moreReplies_keepsStatementCountWithEachParentAuthor() {
        // Given
        val parentRepliers = List(5) { userRepository.saveTestUser() }
        val messageIds =
            parentRepliers.flatMap { parentReplier ->
                val rootMessageId = jdbcTemplate.insertTestMessage(userRepository.saveTestUser())
                val replyId = jdbcTemplate.insertTestMessage(parentReplier, parentMessageId = rootMessageId)
                listOf(
                    rootMessageId,
                    replyId,
                    jdbcTemplate.insertTestMessage(author, parentMessageId = replyId, rootMessageId = rootMessageId),
                )
            }
        val messageById = messageRepository.findByIds(messageIds).associateBy { it.id }
        val messages = messageIds.map { messageById.getValue(it) }

        // When
        val oneConversationStatementCount =
            sqlStatementCounter.countStatements { messageResponseAssembler.assemble(messages.take(3), viewerId = null) }
        var responses: JsonNode = objectMapper.createArrayNode()
        val manyConversationsStatementCount =
            sqlStatementCounter.countStatements {
                responses = objectMapper.valueToTree(messageResponseAssembler.assemble(messages, viewerId = null))
            }

        // Then
        assertThat(responses.map { it.path("parentAuthor").path("id").asText() })
            .isEqualTo(parentRepliers.flatMap { listOf("", "", it.id.toString()) })
        assertThat(manyConversationsStatementCount).isEqualTo(oneConversationStatementCount)
    }

    private fun createReply(
        parentMessageId: UUID,
        content: String = "답글",
        user: User? = replier,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(mapOf("content" to content))
            .post("/api/messages/{messageId}/replies", parentMessageId).then()

    private fun getMessage(messageId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(null).get("/open-api/messages/{messageId}", messageId).then().statusCode(HttpStatus.OK.value())

    private fun replyCountOf(messageId: UUID): Int = getMessage(messageId).extract().path("data.replyCount")

    private fun assertRejected(
        response: ValidatableResponse,
        status: StatusIfs,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
        assertThat(jdbcTemplate.queryForList("SELECT id FROM messages WHERE author_id = ?", replier.id)).isEmpty()
    }

    // 답글 요청이 이 트랜잭션의 잠금을 기다리는 것을 본 뒤에 커밋한다. 잠그지 않는 구현은 기다리지 않고 끝나므로 끝난 것도 확인한다.
    private fun awaitWaitingForThisTransactionOrDone(request: CompletableFuture<*>) {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            request.isDone ||
                jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                    Boolean::class.java,
                ) == true
        }
    }
}
