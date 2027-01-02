package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

private const val MESSAGE_CONTENT_REQUIRED_STATUS = 11004
private const val MESSAGE_ROOM_NOT_FOUND_STATUS = 11006

@DisplayName("메시지 작성 통합 테스트")
class MessageCreateIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("방 두 개에 올리면 고른 순서의 방과 함께 돌려주고, 메시지는 한 행, 방 연결은 두 행이 저장된다")
    fun createMessage_twoRooms_savesOneMessageInChosenOrder() {
        // Given
        val chosenRooms = listOf("Kotlin", "PostgreSQL").map { tagRepository.saveTestRoom(it) }.reversed()
        val chosenRoomIds = chosenRooms.map { it.id!! }

        // When
        val response = createMessage(requestOf(chosenRoomIds, content = "본문"))

        // Then
        response
            .statusCode(HttpStatus.CREATED.value())
            .body("data.kind", equalTo("MESSAGE"))
            .body("data.author.id", equalTo(author.id.toString()))
            .body("data.author", equalTo(userSummaryBodyOf(author)))
            .body("data.rooms.id", equalTo(chosenRoomIds.map { it.toString() }))
            .body("data.rooms.name", equalTo(chosenRooms.map { it.name }))
            .body("data.content", equalTo("본문"))
            .body("data.continuedContents", empty<String>())
        assertThat(findIds("SELECT id FROM messages")).containsExactly(messageIdOf(response))
        assertThat(findIds("SELECT tag_id FROM message_rooms ORDER BY position")).containsExactlyElementsOf(chosenRoomIds)
    }

    @Test
    @DisplayName("문단마다 앞뒤 공백을 떼고 공백뿐인 문단은 빼며, 문단 안의 줄바꿈은 그대로 저장한다")
    fun createMessage_blankContinuedContent_savesTrimmedContentsWithoutBlank() {
        // Given
        val request = requestOf(content = " 첫\n문단 \n", continuedContents = listOf("\n둘째\n\n문단 ", " \n\t ", " 셋째 문단"))

        // When
        val response = createMessage(request)

        // Then
        assertCreatedContents(response, content = "첫\n문단", continuedContents = listOf("둘째\n\n문단", "셋째 문단"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " \n "])
    @DisplayName("본문을 비우고 이어 쓴 문단만 보내면 남은 첫 문단이 본문이 된다")
    fun createMessage_blankContentWithContinuedContents_usesFirstRemainingAsContent(blankContent: String) {
        // Given
        val request = requestOf(content = blankContent, continuedContents = listOf(" ", " 둘째 문단 ", "셋째 문단"))

        // When
        val response = createMessage(request)

        // Then
        assertCreatedContents(response, content = "둘째 문단", continuedContents = listOf("셋째 문단"))
    }

    @Test
    @DisplayName("본문도 이어 쓴 문단도 공백뿐이면 내용을 입력하라는 400을 받고 저장되지 않는다")
    fun createMessage_onlyBlankContents_returnsContentRequired() {
        // Given
        val requests = listOf(requestOf(content = " \n\t "), requestOf(content = "", continuedContents = listOf("", " \n ")))

        // When & Then
        requests.forEach { assertRejected(createMessage(it), HttpStatus.BAD_REQUEST, MESSAGE_CONTENT_REQUIRED_STATUS) }
    }

    @Test
    @DisplayName("없는 방이 섞이면 없는 방이 있다는 400을 받고 있는 방에도 저장되지 않는다")
    fun createMessage_unknownRoomIncluded_returnsRoomNotFound() {
        // Given
        val roomIds = listOf(saveRoomId(), UUID.randomUUID())

        // When & Then
        assertRejected(createMessage(requestOf(roomIds)), HttpStatus.BAD_REQUEST, MESSAGE_ROOM_NOT_FOUND_STATUS)
    }

    @Test
    @DisplayName("방 10개, 문단마다 2,000자, 이어 쓴 문단 10개까지 올라가고, 하나라도 벗어나면 400을 받고 저장되지 않는다")
    fun createMessage_outOfLimits_returnsBadRequest() {
        // Given
        val roomIds = List(11) { saveRoomId("방 $it") }
        val longestContent = "가".repeat(2_000)
        val longestContents = List(10) { longestContent }
        val requestAtLimits = requestOf(roomIds.take(10), longestContent, longestContents)
        // FE의 .length와 같은 방법으로 세면 2,001자지만, 눈에 보이는 글자로 세면 1,001자다.
        val tooLongContinuedContent = "가" + "\uD842\uDFB7".repeat(1_000)
        val requestsOutOfLimits =
            mapOf(
                "방 0개" to requestAtLimits + ("roomIds" to emptyList<UUID>()),
                "방 11개" to requestAtLimits + ("roomIds" to roomIds),
                "공백까지 2,001자인 본문" to requestAtLimits + ("content" to "$longestContent "),
                "2,001자인 이어 쓴 문단" to requestAtLimits + ("continuedContents" to listOf("문단", tooLongContinuedContent)),
                "이어 쓴 문단 11개" to requestAtLimits + ("continuedContents" to longestContents + "문단"),
            )

        // When
        val statusesByCase =
            requestsOutOfLimits.mapValues { (_, request) ->
                createMessage(request).extract().let { it.statusCode() to it.path<Int>("status") }
            }

        // Then
        val badRequest = HttpStatus.BAD_REQUEST.value() to DefaultStatus.BAD_REQUEST.getCustomStatusCode()
        assertThat(statusesByCase).isEqualTo(requestsOutOfLimits.mapValues { badRequest })
        assertNothingSaved()
        createMessage(requestAtLimits).statusCode(HttpStatus.CREATED.value())
    }

    @Test
    @DisplayName("참여하지 않은 방에도 참여하지 않은 채로 올리고, 같은 방을 두 번 적으면 처음 적은 자리의 방 하나로 본다")
    fun createMessage_notJoinedRoomTwice_returnsRoomOnceWithoutJoining() {
        // Given
        val (firstRoomId, secondRoomId) = listOf(saveRoomId("Kotlin"), saveRoomId("PostgreSQL"))

        // When & Then
        createMessage(requestOf(listOf(firstRoomId, secondRoomId, firstRoomId)))
            .statusCode(HttpStatus.CREATED.value())
            .body("data.rooms.id", contains(firstRoomId.toString(), secondRoomId.toString()))
        assertThat(findIds("SELECT user_id FROM room_members")).isEmpty()
    }

    @Test
    @DisplayName("로그인하지 않으면 401을, 탈퇴한 사용자의 토큰이면 404를 받고 저장되지 않는다")
    fun createMessage_anonymousOrWithdrawnUser_returnsUnauthorizedOrNotFound() {
        // Given
        val withdrawnUser = userRepository.saveTestUser()
        userRepository.delete(withdrawnUser)

        // When
        val anonymousResponse = createMessage(requestOf(), user = null)
        val withdrawnUserResponse = createMessage(requestOf(), user = withdrawnUser)

        // Then
        assertRejected(anonymousResponse, HttpStatus.UNAUTHORIZED, JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode())
        assertRejected(withdrawnUserResponse, HttpStatus.NOT_FOUND, UserStatus.USER_NOT_FOUND.getCustomStatusCode())
    }

    @Test
    @DisplayName("메시지 작성 API 문서의 400 예시에 내용이 없다는 오류와 없는 방이 있다는 오류가 있다")
    fun apiDocs_createMessage_documentsMessageErrors() {
        // When
        val apiDocs = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val badRequestExamples =
            jacksonObjectMapper().readTree(apiDocs)
                .path("paths").path("/api/messages").path("post")
                .path("responses").path("400")
                .path("content").path("application/json").path("examples")
        assertThat(badRequestExamples.map { it.path("value").path("status").asInt() })
            .contains(MESSAGE_CONTENT_REQUIRED_STATUS, MESSAGE_ROOM_NOT_FOUND_STATUS)
    }

    private fun createMessage(
        request: Map<String, Any>,
        user: User? = author,
    ): ValidatableResponse = jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(request).post("/api/messages").then()

    private fun requestOf(
        roomIds: List<UUID> = listOf(saveRoomId()),
        content: String = "본문",
        continuedContents: List<String>? = null,
    ): Map<String, Any> =
        mapOf("roomIds" to roomIds, "content" to content) + listOfNotNull(continuedContents?.let { "continuedContents" to it })

    private fun saveRoomId(name: String = "방 ${UUID.randomUUID()}"): UUID = tagRepository.saveTestRoom(name).id!!

    private fun assertCreatedContents(
        response: ValidatableResponse,
        content: String,
        continuedContents: List<String>,
    ) {
        response
            .statusCode(HttpStatus.CREATED.value())
            .body("data.content", equalTo(content))
            .body("data.continuedContents", equalTo(continuedContents))
        val savedMessage = messageRepository.findById(messageIdOf(response))
        assertThat(savedMessage?.content).isEqualTo(content)
        assertThat(savedMessage?.continuedContents).isEqualTo(continuedContents)
    }

    private fun assertRejected(
        response: ValidatableResponse,
        httpStatus: HttpStatus,
        status: Int,
    ) {
        response.statusCode(httpStatus.value()).body("status", equalTo(status))
        assertNothingSaved()
    }

    private fun assertNothingSaved() {
        assertThat(findIds("SELECT id FROM messages")).isEmpty()
        assertThat(findIds("SELECT message_id FROM message_rooms")).isEmpty()
    }

    private fun messageIdOf(response: ValidatableResponse): UUID = UUID.fromString(response.extract().path("data.id"))

    private fun findIds(sql: String): List<UUID> = jdbcTemplate.queryForList(sql, UUID::class.java)
}
