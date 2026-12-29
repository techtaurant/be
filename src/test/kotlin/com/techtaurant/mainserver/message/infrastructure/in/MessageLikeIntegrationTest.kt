package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.enums.MessageStatus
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
import io.restassured.RestAssured.given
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
import java.util.concurrent.TimeUnit

@DisplayName("메시지 추천·비추천 통합 테스트")
class MessageLikeIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageLikeLogService: MessageLikeLogService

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
    private lateinit var objectMapper: ObjectMapper

    private val viewer by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }
    private val messageId by lazy { jdbcTemplate.insertTestMessage(viewer) }
    private val replyId by lazy { jdbcTemplate.insertTestMessage(viewer, parentMessageId = messageId) }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("자기 메시지나 답글에 추천, 비추천, 취소를 어떤 순서로 눌러도 점수와 내 상태가 마지막에 누른 것과 같고, 대화의 다른 메시지는 그대로다")
    fun recordMessageLike_everyStatusChange_keepsScoreOfLastStatus(isReply: Boolean) {
        // Given
        val (likedMessageId, untouchedMessageId) = if (isReply) replyId to messageId else messageId to replyId
        val scoreByStatus = mapOf(LikeStatus.LIKE to 1, LikeStatus.DISLIKE to -1, LikeStatus.NONE to 0)
        val likeStatuses =
            listOf("LIKE", "LIKE", "DISLIKE", "NONE", "NONE", "DISLIKE", "DISLIKE", "LIKE", "NONE").map { LikeStatus.valueOf(it) }

        // When
        val likedAndUntouched =
            likeStatuses.map { likeStatus ->
                recordLike(likedMessageId, likeStatus).statusCode(HttpStatus.OK.value())
                scoreAndStatusOf(likedMessageId, viewer) to scoreAndStatusOf(untouchedMessageId, viewer)
            }

        // Then
        assertThat(likedAndUntouched).isEqualTo(likeStatuses.map { (scoreByStatus.getValue(it) to it.name) to (0 to "NONE") })
    }

    @Test
    @DisplayName("추천 상태가 실제로 바뀌었을 때만 바뀌었다고 알려 준다")
    fun recordLike_changedOrSameStatus_returnsWhetherChanged() {
        // Given
        val likeStatuses = listOf("NONE", "LIKE", "LIKE", "DISLIKE", "DISLIKE", "NONE", "NONE").map { LikeStatus.valueOf(it) }

        // When
        val changes = likeStatuses.map { messageLikeLogService.recordLike(messageId, viewer.id!!, it) }

        // Then
        assertThat(changes).containsExactly(false, true, false, true, false, true, false)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("처음 누르는 추천 두 개가 동시에 와도 모두 200을 받고, 한 사람이 보냈으면 점수가 1, 두 사람이 보냈으면 2다")
    fun recordMessageLike_twoConcurrentFirstLikes_countsEachUserOnce(isSameUser: Boolean) {
        // Given
        val users = listOf(viewer, if (isSameUser) viewer else otherUser)

        // When
        val responses = recordLikesWhileLocked(messageId, users)

        // Then
        assertThat(responses.map { it.extract().statusCode() }).containsExactly(HttpStatus.OK.value(), HttpStatus.OK.value())
        assertThat(scoreAndStatusOf(messageId, viewer)).isEqualTo(users.distinct().size to "LIKE")
    }

    @Test
    @DisplayName("추천이 앞선 요청을 기다리는 사이에 대화가 지워지면 410을 받고 점수도 기록도 남지 않는다")
    fun recordMessageLike_deletedWhileWaiting_returnsGone() {
        // Given
        val waitingReplyId = replyId

        // When
        val responses =
            recordLikesWhileLocked(waitingReplyId, listOf(viewer)) { jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now()") }

        // Then
        assertRejected(responses.single(), MessageStatus.MESSAGE_ALREADY_DELETED)
    }

    @Test
    @DisplayName("지운 메시지와 그 아래의 답글에는 410을, 없는 메시지와 내가 차단한 사람의 대화에는 404를 받고 기록이 남지 않는다")
    fun recordMessageLike_unavailableMessage_returnsGoneOrNotFound() {
        // Given
        userBanRepository.save(UserBan(user = viewer, bannedUser = otherUser))
        val deletedMessageId = jdbcTemplate.insertTestMessage(viewer, deletedAt = Instant.now())
        val deletedReplyId = jdbcTemplate.insertTestMessage(viewer, parentMessageId = messageId, deletedAt = Instant.now())
        val replyIdUnderDeleted = jdbcTemplate.insertTestMessage(viewer, parentMessageId = deletedReplyId, rootMessageId = messageId)
        val bannedUserMessageId = jdbcTemplate.insertTestMessage(otherUser)
        val replyIdUnderBannedUser = jdbcTemplate.insertTestMessage(viewer, parentMessageId = bannedUserMessageId)

        // When & Then
        listOf(deletedMessageId, deletedReplyId, replyIdUnderDeleted)
            .forEach { assertRejected(recordLike(it), MessageStatus.MESSAGE_ALREADY_DELETED) }
        listOf(UUID.randomUUID(), bannedUserMessageId, replyIdUnderBannedUser)
            .forEach { assertRejected(recordLike(it), MessageStatus.MESSAGE_NOT_FOUND) }
    }

    @Test
    @DisplayName("추천 상태를 보내지 않거나 LIKE, DISLIKE, NONE이 아닌 값을 보내면 400을 받고 기록이 남지 않는다")
    fun recordMessageLike_missingOrUnknownStatus_returnsBadRequest() {
        listOf(emptyMap(), mapOf("likeStatus" to null), mapOf("likeStatus" to "LOVE")).forEach {
            assertRejected(post("/api/messages/$messageId/like", it), DefaultStatus.BAD_REQUEST)
        }
    }

    @Test
    @DisplayName("로그인하지 않으면 401을, 탈퇴한 사용자의 토큰이면 404를 받고 기록이 남지 않는다")
    fun recordMessageLike_anonymousOrWithdrawnUser_returnsUnauthorizedOrNotFound() {
        // Given
        val withdrawnUser = userRepository.saveTestUser()
        userRepository.delete(withdrawnUser)

        // When & Then
        assertRejected(recordLike(messageId, user = null), JwtStatus.AUTHENTICATION_REQUIRED)
        assertRejected(recordLike(messageId, user = withdrawnUser), UserStatus.USER_NOT_FOUND)
    }

    @Test
    @DisplayName("API 문서에 메시지 추천의 이름과 오류 예시가 있다")
    fun apiDocs_recordMessageLike_documentsNameAndErrors() {
        // When
        val apiDocs = objectMapper.readTree(given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString())

        // Then
        val operation = apiDocs.path("paths").path("/api/messages/{messageId}/like").path("post")
        val errorStatuses =
            listOf("401", "404", "410").flatMap { httpStatus ->
                operation.path("responses").path(httpStatus).path("content").path("application/json").path("examples")
                    .map { it.path("value").path("status").asInt() }
            }
        assertThat(operation.path("operationId").asText()).isEqualTo("recordMessageLike")
        assertThat(errorStatuses).contains(3008, 1002, 11001, 11002)
    }

    private fun post(
        path: String,
        body: Map<String, Any?>,
        user: User? = viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(body).post(path).then()

    private fun recordLike(
        messageId: UUID,
        likeStatus: LikeStatus = LikeStatus.LIKE,
        user: User? = viewer,
    ): ValidatableResponse = post("/api/messages/$messageId/like", mapOf("likeStatus" to likeStatus), user)

    // 요청이 모두 이 트랜잭션의 잠금을 기다리는 것을 본 뒤에 커밋해 요청끼리 반드시 겹치게 한다. 기다리지 않고 끝난 요청도 센다.
    private fun recordLikesWhileLocked(
        messageId: UUID,
        users: List<User>,
        changeBeforeCommit: () -> Unit = {},
    ): List<ValidatableResponse> {
        val requests =
            TransactionTemplate(transactionManager).execute {
                jdbcTemplate.queryForList("SELECT id FROM messages WHERE id = ? FOR UPDATE", messageId)
                changeBeforeCommit()
                users.map { CompletableFuture.supplyAsync { recordLike(messageId, user = it) } }.also { requests ->
                    await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
                        val waitingCount =
                            jdbcTemplate.queryForObject("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted", Int::class.java)!!
                        waitingCount + requests.count { it.isDone } >= requests.size
                    }
                }
            }!!
        return requests.map { it.get(10, TimeUnit.SECONDS) }
    }

    private fun scoreAndStatusOf(
        messageId: UUID,
        viewer: User?,
    ): Pair<Int, String?> =
        jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId).then()
            .statusCode(HttpStatus.OK.value()).extract().let { it.path<Int>("data.likeCount") to it.path<String>("data.likeStatus") }

    private fun assertRejected(
        response: ValidatableResponse,
        status: StatusIfs,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
        assertThat(jdbcTemplate.queryForList("SELECT id FROM message_like_log", UUID::class.java)).isEmpty()
        assertThat(jdbcTemplate.queryForList("SELECT like_count FROM messages", Int::class.java)).containsOnly(0)
    }
}
