package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

private const val MESSAGE_NOT_FOUND_STATUS = 11001
private const val MESSAGE_ALREADY_DELETED_STATUS = 11002

@DisplayName("메시지 한 건 조회 통합 테스트")
class MessageReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val viewer by lazy { userRepository.saveTestUser() }
    private val author by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("로그인하지 않아도 방금 올린 메시지를 작성 응답과 같은 값으로 읽는다")
    fun getMessage_anonymous_returnsSameValueAsCreated() {
        // Given
        val roomIds = listOf("Kotlin", "PostgreSQL").map { tagRepository.saveTestRoom(it).id }
        val request = mapOf("roomIds" to roomIds, "content" to "본문", "continuedContents" to listOf("둘째 문단"))
        val createdMessage =
            jwtTokenProvider.requestAs(author).contentType(ContentType.JSON).body(request).post("/api/messages")
                .then().statusCode(HttpStatus.CREATED.value()).extract().path<Map<String, Any?>>("data")

        // When & Then
        getMessage(UUID.fromString(createdMessage["id"].toString()))
            .statusCode(HttpStatus.OK.value())
            .body("data", equalTo(createdMessage))
    }

    @Test
    @DisplayName("없는 메시지는 404를, 지운 메시지와 지운 답글, 지운 맨 위 메시지 아래의 답글은 410을 받는다")
    fun getMessage_unknownOrDeleted_returnsNotFoundOrGone() {
        // Given
        val deletedMessageId = jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())
        val replyIdUnderDeleted = jdbcTemplate.insertTestMessage(author, parentMessageId = deletedMessageId)
        val messageId = jdbcTemplate.insertTestMessage(author)
        val deletedReplyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId, deletedAt = Instant.now())

        // When & Then
        assertNotFound(getMessage(UUID.randomUUID()))
        listOf(deletedMessageId, replyIdUnderDeleted, deletedReplyId).forEach {
            getMessage(it).statusCode(HttpStatus.GONE.value()).body("status", equalTo(MESSAGE_ALREADY_DELETED_STATUS))
        }
    }

    @Test
    @DisplayName("내가 차단한 사람의 메시지와 그 아래 다른 사람의 답글은 없는 메시지와 똑같이 보이고, 로그인하지 않으면 읽는다")
    fun getMessage_conversationOfBannedUser_returnsSameNotFoundAsUnknown() {
        // Given
        userBanRepository.save(UserBan(user = viewer, bannedUser = author))
        val messageId = jdbcTemplate.insertTestMessage(author)
        val replyId = jdbcTemplate.insertTestMessage(otherUser, parentMessageId = messageId)
        val nestedReplyId = jdbcTemplate.insertTestMessage(otherUser, parentMessageId = replyId, rootMessageId = messageId)
        val messageIds = listOf(messageId, replyId, nestedReplyId)

        // When
        val unknownMessageBody = assertNotFound(getMessage(UUID.randomUUID(), viewer))
        val bannedMessageBodies = messageIds.map { assertNotFound(getMessage(it, viewer)) }

        // Then
        assertThat(bannedMessageBodies).containsOnly(unknownMessageBody)
        messageIds.forEach { assertFound(it, viewer = null) }
    }

    @Test
    @DisplayName("다른 사람의 대화에 내가 차단한 사람이 쓴 답글과, 나를 차단한 사람의 메시지는 읽는다")
    fun getMessage_replyOfBannedUserOrMessageOfUserWhoBannedMe_returnsMessage() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        userBanRepository.save(UserBan(user = author, bannedUser = viewer))
        val messageId = jdbcTemplate.insertTestMessage(author)
        val bannedUserReplyId = jdbcTemplate.insertTestMessage(bannedUser, parentMessageId = messageId)

        // When & Then
        listOf(messageId, bannedUserReplyId).forEach { assertFound(it, viewer) }
    }

    @Test
    @DisplayName("메시지 조회 API 문서의 404와 410 예시에 찾을 수 없다는 오류와 이미 삭제됐다는 오류가 있다")
    fun apiDocs_getMessage_documentsMessageErrors() {
        // When
        val apiDocs = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val responses =
            jacksonObjectMapper().readTree(apiDocs).path("paths").path("/open-api/messages/{messageId}").path("get").path("responses")
        mapOf("404" to MESSAGE_NOT_FOUND_STATUS, "410" to MESSAGE_ALREADY_DELETED_STATUS).forEach { (httpStatus, status) ->
            val examples = responses.path(httpStatus).path("content").path("application/json").path("examples")
            assertThat(examples.map { it.path("value").path("status").asInt() }).contains(status)
        }
    }

    private fun getMessage(
        messageId: UUID,
        viewer: User? = null,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId).then()

    private fun assertFound(
        messageId: UUID,
        viewer: User?,
    ) {
        getMessage(messageId, viewer).statusCode(HttpStatus.OK.value()).body("data.id", equalTo(messageId.toString()))
    }

    private fun assertNotFound(response: ValidatableResponse): String =
        response
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(MESSAGE_NOT_FOUND_STATUS))
            .extract()
            .asString()
}
