package com.techtaurant.mainserver.room.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.entity.UserLink
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

private const val ADMIN_ROOM_PATH = "${SecurityConstants.ADMIN_API_PREFIX}/rooms/{roomId}"
private const val ROOM_NOT_FOUND_STATUS = 12001
private const val ROOM_NAME_CHANGE_NOT_ALLOWED_STATUS = 12002

@DisplayName("관리자의 방 이름 표기와 소개 수정 통합 테스트")
class AdminRoomIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var userLinkRepository: UserLinkRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val admin by lazy { userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN }) }
    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("이름 표기만 바꾸면 소개는 남고 방 목록과 상세, 기존 글과 링크, 메시지에 새 표기가 보인다")
    fun updateRoom_nameOnly_keepsDescriptionAndUpdatesTagEverywhere() {
        // Given
        val room = tagRepository.saveTestRoom("kotlin")
        val roomId = requireNotNull(room.id)
        jdbcTemplate.update("UPDATE tags SET description = ? WHERE id = ?", "기존 소개", roomId)
        val postId = publishPost("kotlin").extract().path<String>("data.id")
        val link = linkRepository.save(Link("링크", "https://example.com/kotlin", "요약", mutableSetOf(room)))
        val company = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.COMPANY })
        userLinkRepository.save(UserLink(user = company, link = link))
        val messageId = messageRepository.saveTestRoomMessage(listOf(room), author, "본문", Instant.now())

        // When
        val response = updateRoom(roomId, mapOf("name" to "Kotlin"))

        // Then
        response.statusCode(HttpStatus.OK.value())
            .body("data.id", equalTo(roomId.toString()))
            .body("data.name", equalTo("Kotlin"))
            .body("data.description", equalTo("기존 소개"))
            .body("data.memberCount", equalTo(1))
            .body("data.onlineCount", equalTo(0))
        getRoom(roomId).body("data.name", equalTo("Kotlin")).body("data.description", equalTo("기존 소개"))
        given().get("/open-api/rooms").then().statusCode(HttpStatus.OK.value())
            .body("data.content.id", contains(roomId.toString()))
            .body("data.content.name", contains("Kotlin"))
        assertPostRoom(postId, roomId, "Kotlin")
        given().get("/open-api/links/{linkId}", link.id).then().statusCode(HttpStatus.OK.value())
            .body("data.tags", contains("Kotlin"))
        given().get("/open-api/messages/{messageId}", messageId).then().statusCode(HttpStatus.OK.value())
            .body("data.rooms.id", contains(roomId.toString()))
            .body("data.rooms.name", contains("Kotlin"))
    }

    @Test
    @DisplayName("이름과 소개를 함께 보내면 이름 앞의 #과 앞뒤 공백을 떼고 두 값을 모두 바꾼다")
    fun updateRoom_nameAndDescription_normalizesNameAndSavesBoth() {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom("spring boot").id)

        // When
        val response = updateRoom(roomId, mapOf("name" to "  ## Spring Boot  ", "description" to "새 소개"))

        // Then
        response.statusCode(HttpStatus.OK.value())
            .body("data.name", equalTo("Spring Boot"))
            .body("data.description", equalTo("새 소개"))
        getRoom(roomId).body("data.name", equalTo("Spring Boot")).body("data.description", equalTo("새 소개"))
    }

    @Test
    @DisplayName("표기를 바꾼 뒤 소문자로 글을 발행해도 같은 방에 이어지고 이름은 되돌아가지 않는다")
    fun createPost_lowercaseTagAfterRoomUpdate_keepsRoomIdAndNewName() {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom("kotlin").id)
        updateRoom(roomId, mapOf("name" to "Kotlin")).statusCode(HttpStatus.OK.value()).body("data.name", equalTo("Kotlin"))

        // When
        val response = publishPost("kotlin")

        // Then
        response.body("data.tags", contains("Kotlin"))
        assertPostRoom(response.extract().path("data.id"), roomId, "Kotlin")
        getRoom(roomId).body("data.name", equalTo("Kotlin"))
    }

    @ParameterizedTest
    @CsvSource("kotlin, Java", "kotlin, golang", "spring boot, springboot")
    @DisplayName("다른 낱말로 바꾸거나 가운데 공백을 없애면 거절하고 원래 이름을 유지한다")
    fun updateRoom_differentName_rejectsWithoutRenaming(
        original: String,
        requested: String,
    ) {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom(original).id)

        // When
        val response = updateRoom(roomId, mapOf("name" to requested))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(ROOM_NAME_CHANGE_NOT_ALLOWED_STATUS))
            .body("message", equalTo("방 이름은 대소문자만 바꿀 수 있습니다"))
        getRoom(roomId).body("data.name", equalTo(original))
    }

    @Test
    @DisplayName("소개만 100자 보내면 이름은 그대로이고 방 상세에 소개가 보인다")
    fun updateRoom_descriptionAtLimit_keepsNameAndSavesDescription() {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom("PostgreSQL").id)
        val description = "가".repeat(100)

        // When
        val response = updateRoom(roomId, mapOf("description" to description))

        // Then
        response.statusCode(HttpStatus.OK.value())
            .body("data.name", equalTo("PostgreSQL"))
            .body("data.description", equalTo(description))
        getRoom(roomId).body("data.name", equalTo("PostgreSQL")).body("data.description", equalTo(description))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   "])
    @DisplayName("빈 문자열이나 공백만 보내면 기존 소개를 지우고 수정 응답과 방 상세에 null을 돌려준다")
    fun updateRoom_blankDescription_clearsDescription(description: String) {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom().id)
        jdbcTemplate.update("UPDATE tags SET description = ? WHERE id = ?", "기존 소개", roomId)

        // When
        val response = updateRoom(roomId, mapOf("description" to description))

        // Then
        val cleared = hasEntry<String, String?>("description", null)
        response.statusCode(HttpStatus.OK.value()).body("data", cleared)
        getRoom(roomId).body("data", cleared)
    }

    @Test
    @DisplayName("소개가 101자면 요청을 거절하고 기존 소개를 유지한다")
    fun updateRoom_descriptionOverLimit_returnsBadRequest() {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom().id)
        jdbcTemplate.update("UPDATE tags SET description = ? WHERE id = ?", "기존 소개", roomId)

        // When
        val response = updateRoom(roomId, mapOf("description" to "가".repeat(101)))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value()).body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        getRoom(roomId).body("data.description", equalTo("기존 소개"))
    }

    @Test
    @DisplayName("로그인하지 않으면 방을 고칠 수 없고 401을 받는다")
    fun updateRoom_anonymous_returnsUnauthorized() {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom().id)

        // When
        val response = updateRoom(roomId, mapOf("name" to "KOTLIN"), requester = null)

        // Then
        response.statusCode(
            HttpStatus.UNAUTHORIZED.value(),
        ).body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
        getRoom(roomId).body("data.name", equalTo("Kotlin"))
    }

    @ParameterizedTest
    @EnumSource(UserRole::class, names = ["USER", "COMPANY"])
    @DisplayName("일반 사용자와 회사 계정은 방을 고칠 수 없고 403을 받는다")
    fun updateRoom_nonAdmin_returnsForbidden(role: UserRole) {
        // Given
        val roomId = requireNotNull(tagRepository.saveTestRoom().id)
        val requester = userRepository.save(author.also { it.role = role })

        // When
        val response = updateRoom(roomId, mapOf("name" to "KOTLIN"), requester)

        // Then
        response.statusCode(HttpStatus.FORBIDDEN.value()).body("status", equalTo(JwtStatus.ACCESS_DENIED.getCustomStatusCode()))
        getRoom(roomId).body("data.name", equalTo("Kotlin"))
    }

    @Test
    @DisplayName("관리자가 없는 방을 고치면 방을 찾을 수 없다는 404를 받는다")
    fun updateRoom_unknownRoom_returnsRoomNotFound() {
        // Given
        val roomId = UUID.randomUUID()

        // When
        val response = updateRoom(roomId, mapOf("description" to "새 소개"))

        // Then
        response.statusCode(HttpStatus.NOT_FOUND.value()).body("status", equalTo(ROOM_NOT_FOUND_STATUS))
    }

    @Test
    @DisplayName("방 수정 API 문서에 이름 변경 거절과 없는 방의 오류 예시가 있다")
    fun apiDocs_updateRoom_documentsBadRequestAndRoomNotFound() {
        // Given
        val request = given()

        // When
        val document = request.get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val operation = jacksonObjectMapper().readTree(document).path("paths").path(ADMIN_ROOM_PATH).path("patch")
        val responses = operation.path("responses")

        fun exampleStatuses(code: String) =
            responses.path(code).path("content").path("application/json").path("examples")
                .map { it.path("value").path("status").asInt() }

        assertAll(
            { assertThat(operation.path("operationId").asText()).isEqualTo("updateRoom") },
            { assertThat(exampleStatuses("400")).contains(ROOM_NAME_CHANGE_NOT_ALLOWED_STATUS) },
            { assertThat(exampleStatuses("404")).contains(ROOM_NOT_FOUND_STATUS) },
        )
    }

    private fun updateRoom(
        roomId: UUID,
        body: Map<String, String>,
        requester: User? = admin,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .header("Accept-Language", "ko")
            .contentType(ContentType.JSON).body(body).patch(ADMIN_ROOM_PATH, roomId).then()

    private fun getRoom(roomId: UUID): ValidatableResponse =
        given().get("/open-api/rooms/{roomId}", roomId).then().statusCode(HttpStatus.OK.value())

    private fun publishPost(name: String): ValidatableResponse =
        jwtTokenProvider.requestAs(author).contentType(ContentType.JSON)
            .body(mapOf("title" to "글", "content" to "본문", "tags" to listOf(name), "status" to PostStatusEnum.PUBLISHED))
            .post("/api/posts").then().statusCode(HttpStatus.CREATED.value())

    private fun assertPostRoom(
        postId: String,
        roomId: UUID,
        name: String,
    ) {
        given().get("/open-api/posts/{postId}", postId).then().statusCode(HttpStatus.OK.value())
            .body("data.tags.id", contains(roomId.toString()))
            .body("data.tags.name", contains(name))
    }
}
