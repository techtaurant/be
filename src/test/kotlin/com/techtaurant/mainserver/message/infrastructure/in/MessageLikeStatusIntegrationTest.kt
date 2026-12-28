package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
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
import java.util.UUID

@DisplayName("메시지 응답의 내 추천 상태 통합 테스트")
class MessageLikeStatusIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var userRepository: UserRepository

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

    @Test
    @DisplayName("메시지를 읽으면 내가 추천한 것은 LIKE, 비추천한 것은 DISLIKE, 다른 사람만 추천한 것은 NONE이고, 로그인하지 않으면 모두 NONE이다")
    fun getMessage_likedByViewerOrOthers_returnsOnlyViewerStatus() {
        // Given
        val messageIds = List(3) { jdbcTemplate.insertTestMessage(otherUser) }
        saveLikeLog(messageIds[0], viewer, isLiked = true)
        saveLikeLog(messageIds[1], viewer, isLiked = false)
        saveLikeLog(messageIds[2], otherUser, isLiked = true)

        // When & Then
        assertThat(messageIds.map { likeStatusOf(it, viewer) }).containsExactly("LIKE", "DISLIKE", "NONE")
        assertThat(messageIds.map { likeStatusOf(it, viewer = null) }).containsExactly("NONE", "NONE", "NONE")
    }

    @Test
    @DisplayName("새로 쓴 메시지와 답글의 응답에도 내 추천 상태가 NONE으로 온다")
    fun createMessageAndReply_justCreated_returnsNoneStatus() {
        // Given
        val messageId = jdbcTemplate.insertTestMessage(otherUser)
        val messageRequest = mapOf("roomIds" to listOf(tagRepository.saveTestRoom("Kotlin").id), "content" to "본문")

        // When & Then
        post("/api/messages", messageRequest).statusCode(HttpStatus.CREATED.value()).body("data.likeStatus", equalTo("NONE"))
        post("/api/messages/$messageId/replies", mapOf("content" to "답글"))
            .statusCode(HttpStatus.CREATED.value()).body("data.likeStatus", equalTo("NONE"))
    }

    @Test
    @DisplayName("메시지 20개를 조립해도 1개일 때와 SQL 수가 같고, 로그인하지 않으면 내 추천 상태를 조회하지 않아 SQL 수가 더 적다")
    fun assemble_moreMessages_keepsStatementCountWithViewerStatus() {
        // Given
        val messageIds = List(20) { jdbcTemplate.insertTestMessage(otherUser) }
        messageIds.forEachIndexed { index, id -> if (index % 3 != 2) saveLikeLog(id, viewer, isLiked = index % 3 == 0) }
        val messages = messageRepository.findByIds(messageIds).sortedBy { messageIds.indexOf(it.id) }
        var responses: JsonNode = objectMapper.createArrayNode()

        // When
        val anonymousStatementCount = sqlStatementCounter.countStatements { messageResponseAssembler.assemble(messages, viewerId = null) }
        val oneMessageStatementCount =
            sqlStatementCounter.countStatements { messageResponseAssembler.assemble(messages.take(1), viewer.id) }
        val manyMessagesStatementCount =
            sqlStatementCounter.countStatements {
                responses = objectMapper.valueToTree(messageResponseAssembler.assemble(messages, viewer.id))
            }

        // Then
        assertThat(responses.map { it.path("likeStatus").asText() }).isEqualTo(List(20) { listOf("LIKE", "DISLIKE", "NONE")[it % 3] })
        assertThat(manyMessagesStatementCount).isEqualTo(oneMessageStatementCount)
        assertThat(anonymousStatementCount).isLessThan(oneMessageStatementCount)
    }

    @Test
    @DisplayName("API 문서에서 메시지 응답의 추천 상태는 늘 오는 값이다")
    fun apiDocs_messageResponse_requiresLikeStatus() {
        // When
        val apiDocs = objectMapper.readTree(given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString())

        // Then
        assertThat(apiDocs.at("/components/schemas/MessageResponse/required").map { it.asText() }).contains("likeStatus")
    }

    private fun post(
        path: String,
        body: Map<String, Any?>,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).contentType(ContentType.JSON).body(body).post(path).then()

    private fun likeStatusOf(
        messageId: UUID,
        viewer: User?,
    ): String? =
        jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId).then()
            .statusCode(HttpStatus.OK.value()).extract().path("data.likeStatus")

    private fun saveLikeLog(
        messageId: UUID,
        user: User,
        isLiked: Boolean,
    ) {
        jdbcTemplate.update(
            """
            INSERT INTO message_like_log (id, message_id, user_id, is_liked, created_at_utc, updated_at_utc)
            VALUES (gen_random_uuid(), ?, ?, ?, now(), now())
            """.trimIndent(),
            messageId,
            user.id,
            isLiked,
        )
    }
}
