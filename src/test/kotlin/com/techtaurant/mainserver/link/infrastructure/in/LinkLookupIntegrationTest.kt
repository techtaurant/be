package com.techtaurant.mainserver.link.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkReadLogRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkViewLogRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus

@DisplayName("주소로 링크 찾기 통합 테스트")
class LinkLookupIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var linkViewLogRepository: LinkViewLogRepository

    @Autowired
    private lateinit var linkReadLogRepository: LinkReadLogRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("등록된 링크의 주소에 www.와 utm_source를 붙여 찾아도 그 링크와 정규 주소를 받는다")
    fun lookupLink_registeredUrlWithTracking_returnsLink() {
        // Given
        val link = saveRegisteredLink()
        val user = userRepository.saveTestUser()

        // When
        val response = lookupLink("https://www.example.com/a?utm_source=x", requester = user)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body(
                "data",
                equalTo(
                    mapOf(
                        "canonicalUrl" to CANONICAL_URL,
                        "link" to
                            mapOf(
                                "id" to link.id.toString(),
                                "title" to link.title,
                                "canonicalUrl" to CANONICAL_URL,
                                "conversationCount" to 0,
                            ),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("처음 보는 주소를 찾으면 링크 없이 정규 주소만 받는다")
    fun lookupLink_unregisteredUrl_returnsNullLink() {
        // Given
        saveRegisteredLink()

        // When
        val response = lookupLink("http://www.example.com/new/?utm_source=x")

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data", equalTo(mapOf("canonicalUrl" to "https://example.com/new", "link" to null)))
    }

    @ParameterizedTest
    @ValueSource(strings = ["mailto:a@example.org", "localhost:3000/a", ""])
    @DisplayName("링크로 읽을 수 없는 주소를 찾으면 400을 받는다")
    fun lookupLink_unreadableUrl_returnsBadRequest(url: String) {
        lookupLink(url)
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(INVALID_LINK_URL_STATUS))
    }

    @ParameterizedTest
    @MethodSource("urlsWithControlCharacter")
    @DisplayName("제어 문자가 든 주소를 찾으면 400을 받는다")
    fun lookupLink_controlCharacter_returnsBadRequest(url: String) {
        lookupLink(url)
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(INVALID_LINK_URL_STATUS))
    }

    @Test
    @DisplayName("탭과 줄바꿈이 섞인 주소를 찾으면 그것을 뺀 정규 주소를 받는다")
    fun lookupLink_tabAndLineBreak_returnsCanonicalUrl() {
        lookupLink("https://example.com/a\r\n/b\t?x=1\n")
            .statusCode(HttpStatus.OK.value())
            .body("data.canonicalUrl", equalTo("https://example.com/a/b?x=1"))
    }

    @Test
    @DisplayName("경로에 %00을 글자 그대로 적은 주소를 찾으면 정규 주소를 받는다")
    fun lookupLink_percentEncodedNulInPath_returnsCanonicalUrl() {
        lookupLink("https://example.com/a%00b")
            .statusCode(HttpStatus.OK.value())
            .body("data.canonicalUrl", equalTo("https://example.com/a%00b"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "http://127.0.0.1/a", "http://2130706433/a", "https://a.internal/b",
            "https://a.local/b", "https://a.localhost/b", "https://a.home.arpa/b",
            "http://[::1]/a", "http://[::ffff:127.0.0.1]/a",
        ],
    )
    @DisplayName("IP 주소나 내부 이름을 가리키는 주소를 찾으면 400을 받는다")
    fun lookupLink_internalHost_returnsBadRequest(url: String) {
        lookupLink(url)
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(INVALID_LINK_URL_STATUS))
    }

    @ParameterizedTest
    @ValueSource(strings = ["https://home.arpa/a", "https://www.home.arpa/a"])
    @DisplayName("내부 이름 home.arpa 자체를 가리키는 주소를 찾으면 400을 받는다")
    fun lookupLink_homeArpaHost_returnsBadRequest(url: String) {
        lookupLink(url)
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(INVALID_LINK_URL_STATUS))
    }

    @Test
    @DisplayName("내부 이름과 끝 글자만 겹치는 주소를 찾으면 정규 주소를 받는다")
    fun lookupLink_hostEndingWithInternalNameLetters_returnsCanonicalUrl() {
        lookupLink("https://nothome.arpa/a")
            .statusCode(HttpStatus.OK.value())
            .body("data.canonicalUrl", equalTo("https://nothome.arpa/a"))
    }

    @Test
    @DisplayName("정규 주소에서 빠지는 추적 파라미터에 제어 문자가 든 주소를 찾아도 400을 받는다")
    fun lookupLink_controlCharacterInTrackingParameter_returnsBadRequest() {
        lookupLink("https://example.com/a?utm_source=\u0000")
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(INVALID_LINK_URL_STATUS))
    }

    @Test
    @DisplayName("로그인하지 않아도 등록된 링크를 찾는다")
    fun lookupLink_anonymous_returnsLink() {
        // Given
        val link = saveRegisteredLink()

        // When
        val response = lookupLink(CANONICAL_URL, requester = null)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data.link.id", equalTo(link.id.toString()))
    }

    @Test
    @DisplayName("주소로 링크를 찾아도 그 링크의 조회수와 열람 기록은 늘지 않는다")
    fun lookupLink_registeredUrl_keepsViewCountAndLogs() {
        // Given
        val linkId = requireNotNull(saveRegisteredLink().id)
        val user = userRepository.saveTestUser()

        // When
        val response = lookupLink(CANONICAL_URL, requester = user)

        // Then
        response.body("data.link.id", equalTo(linkId.toString()))
        assertThat(linkRepository.findById(linkId).get().viewCount).isZero()
        assertThat(linkViewLogRepository.findAll()).isEmpty()
        assertThat(linkReadLogRepository.existsByUserIdAndLinkId(requireNotNull(user.id), linkId)).isFalse()
    }

    @Test
    @DisplayName("API 문서의 400 응답에서 등록할 수 없는 주소의 예시를 본다")
    fun lookupLink_apiDocs_documentsInvalidLinkUrl() {
        given()
            .`when`()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body(
                "paths.'/open-api/links/lookup'.get.responses.'400'.content.'application/json'.examples.collect { it.value.value }",
                hasItem(hasEntry("status", INVALID_LINK_URL_STATUS)),
            )
    }

    private fun saveRegisteredLink(): Link =
        linkRepository.save(
            Link(title = "등록된 링크", url = "https://www.example.com/a/", summary = "요약", canonicalUrl = CANONICAL_URL),
        )

    private fun lookupLink(
        url: String,
        requester: User? = null,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .queryParam("url", url)
            .`when`()
            .get("/open-api/links/lookup")
            .then()

    private companion object {
        const val CANONICAL_URL = "https://example.com/a"
        const val INVALID_LINK_URL_STATUS = 6011

        @JvmStatic
        fun urlsWithControlCharacter(): List<Named<String>> =
            listOf(
                named("쿼리의 NUL", "https://example.com/a?x=\u0000"),
                named("쿼리의 U+0001", "https://example.com/a?x=\u0001"),
                named("경로의 NUL", "https://example.com/a\u0000b"),
                named("# 뒤의 NUL", "https://example.com/a#\u0000"),
            )
    }
}
