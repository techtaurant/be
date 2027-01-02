package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.requestWhileLocked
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
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("메시지 리포스트 통합 테스트")
class MessageRepostIntegrationTest : IntegrationTest() {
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
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val viewer by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }
    private val messageId by lazy { jdbcTemplate.insertTestMessage(viewer) }

    @Test
    @DisplayName("자기 메시지를 두 번 리포스트하면 모두 201을 받고 수가 1이며, 두 번 취소하면 모두 204를 받고 수가 0이다")
    fun repostAndCancel_twiceEach_changesCountOnce() {
        // Given
        val requests = listOf(::repost, ::repost, ::cancelRepost, ::cancelRepost)

        // When
        val results = requests.map { it(messageId, viewer).extract().statusCode() to repostCountAndStatusOf(messageId) }

        // Then
        assertThat(results).containsExactly(201 to (1 to true), 201 to (1 to true), 204 to (0 to false), 204 to (0 to false))
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("리포스트 두 개가 동시에 와도 모두 201을 받고, 한 사람이 보냈으면 수가 1, 두 사람이 보냈으면 2다")
    fun repostMessage_twoConcurrentRequests_countsEachUserOnce(isSameUser: Boolean) {
        // Given
        val secondUser = if (isSameUser) viewer else otherUser

        // When
        val responses =
            jdbcTemplate.requestWhileLocked(
                "SELECT id FROM messages WHERE id = '$messageId' FOR UPDATE",
                { repost(messageId) },
                { repost(messageId, secondUser) },
            )

        // Then
        responses.forEach { it.statusCode(HttpStatus.CREATED.value()) }
        assertThat(repostCountAndStatusOf(messageId)).isEqualTo((if (isSameUser) 1 else 2) to true)
    }

    @Test
    @DisplayName("두 사람이 리포스트하면 수는 2이고 누른 두 사람에게만 리포스트했다고 보이며, 누르지 않은 사람이 취소해도 그대로다")
    fun repostMessage_twoUsers_showsRepostedOnlyToThem() {
        // Given
        val userWithoutRepost = userRepository.saveTestUser()

        // When
        repost(messageId, viewer)
        repost(messageId, otherUser)
        cancelRepost(messageId, userWithoutRepost)

        // Then
        assertThat(listOf(viewer, otherUser, userWithoutRepost, null).map { repostCountAndStatusOf(messageId, it) })
            .containsExactly(2 to true, 2 to true, 2 to false, 2 to false)
    }

    @Test
    @DisplayName("로그인한 사람에게 메시지 20개를 조립해도 1개일 때와 SQL 수가 같고, 그 사람이 리포스트한 메시지만 true다")
    fun assemble_moreMessages_keepsStatementCountWithViewerReposts() {
        // Given
        val messageIds = List(20) { jdbcTemplate.insertTestMessage(otherUser) }
        messageIds.forEachIndexed { index, id -> if (index % 3 != 2) repost(id, if (index % 3 == 0) viewer else otherUser) }
        val messages = messageRepository.findByIds(messageIds).sortedBy { messageIds.indexOf(it.id) }
        var responses = emptyList<MessageResponse>()

        // When
        val (oneMessageStatementCount, manyMessagesStatementCount) =
            listOf(messages.take(1), messages).map {
                sqlStatementCounter.countStatements { responses = messageResponseAssembler.assemble(it, viewer.id) }
            }

        // Then
        assertThat(responses.map { it.isReposted }).isEqualTo(List(20) { it % 3 == 0 })
        assertThat(manyMessagesStatementCount).isEqualTo(oneMessageStatementCount)
    }

    @Test
    @DisplayName("답글을 리포스트하면 400을 받고, 취소하면 204를 받으며, 답글은 리포스트하지 않은 것으로 보인다")
    fun repostMessage_reply_returnsBadRequestOnlyWhenReposting() {
        // Given
        val replyId = jdbcTemplate.insertTestMessage(viewer, parentMessageId = messageId)

        // When & Then
        assertRejected(repost(replyId), MessageStatus.MESSAGE_REPLY_NOT_REPOSTABLE)
        cancelRepost(replyId).statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(repostCountAndStatusOf(replyId)).isEqualTo(0 to false)
    }

    @Test
    @DisplayName("지운 메시지와 그 답글에는 410을, 없는 메시지와 내가 차단한 사람의 대화, 탈퇴한 사용자의 토큰에는 404를, 로그인하지 않으면 401을 받는다")
    fun repostAndCancel_unavailableMessageOrUser_returnsError() {
        // Given
        userBanRepository.save(UserBan(user = viewer, bannedUser = otherUser))
        val deletedMessageId = jdbcTemplate.insertTestMessage(viewer, deletedAt = Instant.now())
        val replyIdUnderDeleted = jdbcTemplate.insertTestMessage(viewer, parentMessageId = deletedMessageId)
        val bannedUserMessageId = jdbcTemplate.insertTestMessage(otherUser)
        val replyIdUnderBannedUser = jdbcTemplate.insertTestMessage(viewer, parentMessageId = bannedUserMessageId)
        val withdrawnUser = userRepository.saveTestUser().also { userRepository.delete(it) }

        // When & Then
        listOf(deletedMessageId, replyIdUnderDeleted)
            .forEach { assertBothRejected(it, viewer, MessageStatus.MESSAGE_ALREADY_DELETED) }
        listOf(UUID.randomUUID(), bannedUserMessageId, replyIdUnderBannedUser)
            .forEach { assertBothRejected(it, viewer, MessageStatus.MESSAGE_NOT_FOUND) }
        assertBothRejected(messageId, withdrawnUser, UserStatus.USER_NOT_FOUND)
        assertBothRejected(messageId, user = null, JwtStatus.AUTHENTICATION_REQUIRED)
    }

    @Test
    @DisplayName("리포스트와 취소가 앞선 요청을 기다리는 사이에 메시지가 지워지면 410을 받고 기록이 남지 않는다")
    fun repostAndCancel_deletedWhileWaiting_returnsGone() {
        // When
        val responses =
            jdbcTemplate.requestWhileLocked(
                "UPDATE messages SET deleted_at_utc = now() WHERE id = '$messageId'",
                { repost(messageId) },
                { cancelRepost(messageId) },
            )

        // Then
        responses.forEach { assertRejected(it, MessageStatus.MESSAGE_ALREADY_DELETED) }
    }

    @Test
    @DisplayName("API 문서에 리포스트와 취소의 이름과 오류 예시가 있고, 메시지 응답의 리포스트 여부는 늘 오는 값이다")
    fun apiDocs_messageRepost_documentsNamesErrorsAndRequiredField() {
        // When
        val apiDocs = objectMapper.readTree(given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString())

        // Then
        val operations = apiDocs.path("paths").path("/api/messages/{messageId}/repost")
        assertThat(operations.map { it.path("operationId").asText() }).containsExactlyInAnyOrder("repostMessage", "cancelMessageRepost")
        assertThat(errorStatusesOf(operations.path("post"))).contains(11007, 3008, 1002, 11001, 11002)
        assertThat(errorStatusesOf(operations.path("delete"))).contains(3008, 1002, 11001, 11002).doesNotContain(11007)
        assertThat(apiDocs.at("/components/schemas/MessageResponse/required").map { it.asText() }).contains("isReposted")
    }

    private fun repost(
        messageId: UUID,
        user: User? = viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(user).post("/api/messages/{messageId}/repost", messageId).then()

    private fun cancelRepost(
        messageId: UUID,
        user: User? = viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(user).delete("/api/messages/{messageId}/repost", messageId).then()

    private fun repostCountAndStatusOf(
        messageId: UUID,
        viewer: User? = this.viewer,
    ): Pair<Int, Boolean?> =
        jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId).then()
            .statusCode(HttpStatus.OK.value()).extract().let { it.path<Int>("data.repostCount") to it.path<Boolean>("data.isReposted") }

    private fun errorStatusesOf(operation: JsonNode): List<Int> =
        listOf("400", "401", "404", "410").flatMap { httpStatus ->
            operation.path("responses").path(httpStatus).path("content").path("application/json").path("examples")
                .map { it.path("value").path("status").asInt() }
        }

    private fun assertBothRejected(
        messageId: UUID,
        user: User?,
        status: StatusIfs,
    ) {
        listOf(::repost, ::cancelRepost).forEach { assertRejected(it(messageId, user), status) }
    }

    private fun assertRejected(
        response: ValidatableResponse,
        status: StatusIfs,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
        assertThat(jdbcTemplate.queryForList("SELECT message_id FROM message_reposts")).isEmpty()
        assertThat(jdbcTemplate.queryForList("SELECT repost_count FROM messages", Int::class.java)).containsOnly(0)
    }
}
