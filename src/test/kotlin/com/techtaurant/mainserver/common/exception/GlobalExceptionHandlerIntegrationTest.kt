package com.techtaurant.mainserver.common.exception

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured
import io.restassured.RestAssured.given
import io.restassured.config.EncoderConfig
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("전역 예외 처리 통합 테스트")
class GlobalExceptionHandlerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @ParameterizedTest
    @CsvSource("sort, NOPE", "categoryId, abc", "size, abc")
    @DisplayName("요청값이 타입에 맞지 않으면 400과 그 값의 이름을 돌려준다")
    fun getPosts_mismatchedParameterType_returnsBadRequestWithParameterName(
        parameterName: String,
        parameterValue: String,
    ) {
        // When
        val response = given().queryParam(parameterName, parameterValue).get("/open-api/posts").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data.errors", equalTo(mapOf(parameterName to "Invalid value")))
            .body("message", equalTo("Wrong Request"))
    }

    @Test
    @DisplayName("주소의 id가 UUID가 아니면 400과 그 값의 이름을 돌려준다")
    fun getPostDetail_nonUuidPostId_returnsBadRequestWithPathVariableName() {
        // When
        val response = given().get("/open-api/posts/abc").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data.errors", equalTo(mapOf("postId" to "Invalid value")))
    }

    @Test
    @DisplayName("주소의 id가 공백이면 UUID가 아닌 id와 같은 400을 돌려준다")
    fun getPostDetail_blankPostId_returnsBadRequestWithPathVariableName() {
        // When
        val response = given().get("/open-api/posts/{postId}", " ").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data.errors", equalTo(mapOf("postId" to "Invalid value")))
            .body("message", equalTo("Wrong Request"))
    }

    @Test
    @DisplayName("필수 요청값이 없으면 400과 그 값의 이름을 돌려준다")
    fun getNameAvailability_missingName_returnsBadRequestWithParameterName() {
        // Given
        val user = userRepository.saveTestUser()

        // When
        val response = jwtTokenProvider.requestAs(user).get("/api/organizations/name-availability").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data.errors", equalTo(mapOf("name" to "Missing value")))
    }

    @ParameterizedTest
    @ValueSource(strings = ["{", "{}", ""])
    @DisplayName("깨진 JSON, 필수 필드가 없는 본문, 빈 본문은 내부 클래스 이름 없이 400을 돌려준다")
    fun createOrganization_unreadableBody_returnsBadRequestWithoutInternalClassName(requestBody: String) {
        // Given
        val user = userRepository.saveTestUser()

        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .contentType(ContentType.JSON)
                .body(requestBody)
                .post("/api/organizations")
                .then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data", nullValue())
            .body(not(containsString("com.techtaurant")))
    }

    @Test
    @DisplayName("본문의 enum에 모르는 값을 보내면 보낸 값과 내부 클래스 이름 없이 400을 돌려준다")
    fun updateMemberRole_unknownRole_returnsBadRequestWithoutSentValue() {
        // Given
        val user = userRepository.saveTestUser()

        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .contentType(ContentType.JSON)
                .body("""{"role":"NOPE"}""")
                .patch("/api/organizations/${UUID.randomUUID()}/members/${UUID.randomUUID()}")
                .then()

        // Then
        response
            .hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data", nullValue())
            .body(not(containsString("NOPE")))
            .body(not(containsString("com.techtaurant")))
    }

    @ParameterizedTest
    @ValueSource(strings = [" xyz", "{}"])
    @DisplayName("JSON 본문 뒤에 다른 글자나 JSON이 더 붙어 있으면 400을 돌려주고 글을 저장하지 않는다")
    fun createPost_trailingContentAfterJson_returnsBadRequestWithoutSavingPost(trailingContent: String) {
        // When
        val response = requestCreatePost("""{"title":"글","content":"본문"}$trailingContent""")

        // Then
        response.isUnreadableBodyError()
        assertEquals(emptyList<PostStatusEnum>(), savedPostStatuses())
    }

    @Test
    @DisplayName("본문의 enum에 숫자를 보내면 순번으로 읽지 않고 400을 돌려주며 글을 저장하지 않는다")
    fun createPost_numericStatus_returnsBadRequestWithoutSavingPost() {
        // When
        val response = requestCreatePost("""{"title":"글","content":"본문","status":0}""")

        // Then
        response.isUnreadableBodyError()
        assertEquals(emptyList<PostStatusEnum>(), savedPostStatuses())
    }

    @Test
    @DisplayName("본문의 enum에 이름을 문자열로 보내면 그 값으로 저장한다")
    fun createPost_statusName_savesPostWithThatStatus() {
        // When
        val response = requestCreatePost("""{"title":"글","content":"본문","status":"PRIVATE"}""")

        // Then
        response.statusCode(HttpStatus.CREATED.value())
        assertEquals(listOf(PostStatusEnum.PRIVATE), savedPostStatuses())
    }

    @Test
    @DisplayName("JSON 본문 뒤에 공백과 줄바꿈만 있으면 그대로 저장한다")
    fun createPost_trailingWhitespaceAfterJson_savesPost() {
        // When
        val response = requestCreatePost("""{"title":"글","content":"본문"}""" + " \t\r\n\n")

        // Then
        response.statusCode(HttpStatus.CREATED.value())
        assertEquals(listOf(PostStatusEnum.PUBLISHED), savedPostStatuses())
    }

    @Test
    @DisplayName("없는 주소를 부르면 404를 돌려준다")
    fun openApi_unknownPath_returnsNotFound() {
        // When
        val response = given().get("/open-api/nope").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.NOT_FOUND)
            .body("data", nullValue())
    }

    @Test
    @DisplayName("허용하지 않는 메서드로 부르면 405와 허용하는 메서드를 돌려준다")
    fun posts_unsupportedMethod_returnsMethodNotAllowedWithAllowHeader() {
        // When
        val response = given().delete("/open-api/posts").then()

        // Then
        response
            .hasErrorStatus(HttpStatus.METHOD_NOT_ALLOWED)
            .header(HttpHeaders.ALLOW, containsString("GET"))
            .body("data", nullValue())
            .body("message", equalTo("Method Not Allowed"))
    }

    @Test
    @DisplayName("JSON을 받는 API에 다른 Content-Type으로 보내면 415를 돌려준다")
    fun createOrganization_textPlainBody_returnsUnsupportedMediaType() {
        // Given
        val user = userRepository.saveTestUser()

        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .contentType(ContentType.TEXT)
                .body("""{"name":"테크식당"}""")
                .post("/api/organizations")
                .then()

        // Then
        response
            .hasErrorStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
            .body("data", nullValue())
    }

    @Test
    @DisplayName("본문을 YAML로 보내면 415를 돌려주고 글을 저장하지 않는다")
    fun createPost_yamlBody_returnsUnsupportedMediaTypeWithoutSavingPost() {
        // Given
        val yamlAsText = EncoderConfig.encoderConfig().encodeContentTypeAs(YAML_CONTENT_TYPE, ContentType.TEXT)

        // When
        val response =
            jwtTokenProvider.requestAs(userRepository.saveTestUser())
                .config(RestAssured.config().encoderConfig(yamlAsText))
                .contentType(YAML_CONTENT_TYPE)
                .body("title: post\ncontent: body\n")
                .post("/api/posts")
                .then()

        // Then
        response
            .hasErrorStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
            .body("data", nullValue())
        assertEquals(emptyList<PostStatusEnum>(), savedPostStatuses())
    }

    @Test
    @DisplayName("로그인하지 않으면 없는 주소여도 404가 아니라 401을 돌려준다")
    fun api_unknownPathWithoutLogin_returnsUnauthorized() {
        // When
        val response = given().get("/api/nope").then()

        // Then
        response
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    private fun requestCreatePost(requestBody: String): ValidatableResponse =
        jwtTokenProvider.requestAs(userRepository.saveTestUser())
            .contentType(ContentType.JSON)
            .body(requestBody)
            .post("/api/posts")
            .then()

    private fun savedPostStatuses(): List<PostStatusEnum> = postRepository.findAll().map { it.status }

    private fun ValidatableResponse.isUnreadableBodyError(): ValidatableResponse =
        hasErrorStatus(HttpStatus.BAD_REQUEST)
            .body("data", nullValue())
            .body("message", equalTo("Wrong Request"))
            .body(not(containsString("com.techtaurant")))

    private fun ValidatableResponse.hasErrorStatus(expectedStatus: HttpStatus): ValidatableResponse =
        statusCode(expectedStatus.value())
            .body("status", equalTo(expectedStatus.value()))

    private companion object {
        const val YAML_CONTENT_TYPE = "application/yaml"
    }
}
