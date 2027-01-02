package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.initializeMcp
import com.techtaurant.mainserver.agent.mcpRequest
import com.techtaurant.mainserver.agent.postMcp
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtProperties
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.OffsetDateTime
import java.util.UUID

@DisplayName("에이전트 토큰으로 MCP 서버 연결")
class McpConnectionIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var properties: JwtProperties

    @Autowired private lateinit var jdbc: JdbcTemplate

    private val operator by lazy { users.saveTestUser() }
    private val created by lazy {
        val body = mapOf("accountUserId" to operator.id, "name" to "mcp", "scopes" to listOf("READ"), "expiryDays" to 90)
        jwt.requestAs(operator).contentType("application/json").body(body)
            .post("/api/agent-tokens").then().statusCode(201).extract().jsonPath()
    }
    private val token get() = created.getString("data.token")
    private val id get() = UUID.fromString(created.getString("data.id"))

    @Test
    @DisplayName("규격 버전과 읽기 전용 방 목록·링크 찾기·글 읽기 도구를 받고 토큰을 폐기하면 바로 다음 요청부터 거절된다")
    fun connect_validToken_listsReadOnlyToolsUntilRevoked() {
        // Given
        val active = token

        // When
        val init = mcpRequest(active).initializeMcp()
        val tools = mcpRequest(active).postMcp("tools/list")
        jwt.requestAs(operator).delete("/api/agent-tokens/{id}", id).then().statusCode(204)
        val revoked = mcpRequest(active).postMcp("tools/list")

        // Then
        assertAll(
            {
                init.then().statusCode(200).body("jsonrpc", equalTo("2.0")).body("id", equalTo(1))
                    .body("result.protocolVersion", equalTo("2025-11-25")).body("result.serverInfo.name", equalTo("buzzet"))
            },
            {
                tools.then().statusCode(200).body("result.tools.name", containsInAnyOrder("list_rooms", "find_link", "read_post"))
                    .body("result.tools.annotations.readOnlyHint", equalTo(listOf(true, true, true)))
            },
            { revoked.assertInvalidToken() },
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["missing", "malformed", "unknown", "revoked", "expired", "token", "access_token"])
    @DisplayName("헤더에 토큰이 없거나 형식이 틀리거나 미등록·폐기·만료된 토큰이면 같은 인증 오류를 준다")
    fun connect_invalidToken_returnsBearerChallenge(reason: String) {
        // Given
        val request =
            when (reason) {
                "missing" -> mcpRequest()
                "malformed" -> mcpRequest("bz_live_invalid")
                "unknown" -> mcpRequest("bz_live_" + UUID.randomUUID().toString().replace("-", ""))
                "token", "access_token" -> mcpRequest().queryParam(reason, token)
                "revoked" -> mcpRequest(token).also { jdbc.update("UPDATE agent_tokens SET revoked_at_utc = now() WHERE id = ?", id) }
                "expired" -> mcpRequest(token).also { jdbc.update("UPDATE agent_tokens SET expires_at_utc = now() WHERE id = ?", id) }
                else -> error(reason)
            }

        // When
        val response = request.initializeMcp()

        // Then
        response.assertInvalidToken()
    }

    private fun Response.assertInvalidToken() {
        assertAll(
            { assertThat(statusCode).isEqualTo(401) },
            { assertThat(path<Int?>("status")).isEqualTo(13020) },
            { assertThat(getHeader("WWW-Authenticate")).isEqualTo("Bearer") },
        )
    }

    @Test
    @DisplayName("에이전트 토큰으로만 인증하고 형식이 틀린 로그인 쿠키도 지우지 않는다")
    fun connect_loginCookie_requiresAgentToken() {
        // Given
        val cookie = jwt.accessTokenOf(users.saveTestUser())

        // When
        val alone = mcpRequest().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, cookie).initializeMcp()
        val both = mcpRequest(token).cookie(JwtConstants.ACCESS_TOKEN_COOKIE, cookie).initializeMcp()
        val malformed = mcpRequest(token).cookie(JwtConstants.ACCESS_TOKEN_COOKIE, "not-a-jwt").initializeMcp()

        // Then
        assertAll(
            { alone.assertInvalidToken() },
            { both.then().statusCode(200) },
            { malformed.then().statusCode(200) },
            { assertThat(malformed.getHeader("Set-Cookie")).isNull() },
        )
    }

    @Test
    @DisplayName("에이전트 토큰은 화면용 API를 열지 못한다")
    fun getAgents_agentTokenOnly_returnsUnauthorized() {
        // Given
        val request = mcpRequest(token)

        // When
        val response = request.get("/api/agents")

        // Then
        response.then().statusCode(401).body("status", equalTo(3008))
    }

    @Test
    @DisplayName("GET, Origin 헤더, 1 MiB 초과 본문은 각각 405, 403, 413으로 본문 없이 거절한다")
    fun connect_invalidTransport_returnsEmptyErrorResponses() {
        // Given
        val padding = "x".repeat(1024 * 1024)

        // When
        val get = mcpRequest(token).get("/mcp")
        val origin = mcpRequest(token).header("Origin", "https://example.com").initializeMcp()
        val oversized = mcpRequest(token).postMcp("tools/list", mapOf("padding" to padding))

        // Then
        assertAll(
            { get.then().statusCode(405).body(equalTo("")) },
            { origin.then().statusCode(403).body(equalTo("")) },
            { oversized.then().statusCode(413).body(equalTo("")) },
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["invalidJson", "application/json", "text/event-stream", "*/*"])
    @DisplayName("JSON이 아니거나 Accept에 두 형식이 함께 없으면 스택 트레이스 없이 400을 준다")
    fun connect_invalidBodyOrAccept_returnsBadRequest(reason: String) {
        // Given
        val active = token

        // When
        val response =
            if (reason == "invalidJson") {
                mcpRequest(active).body("not json").post("/mcp")
            } else {
                mcpRequest(active, reason).initializeMcp()
            }

        // Then
        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.asString()).isNotBlank().doesNotContain("stackTrace")
    }

    @Test
    @DisplayName("5분 안에는 마지막 사용 시각을 유지하고 6분 전 값은 갱신한다")
    fun connect_repeatedUse_updatesLastUsedAtAfterFiveMinutes() {
        // Given
        fun lastUsedAt() = jdbc.queryForObject("SELECT last_used_at_utc FROM agent_tokens WHERE id = ?", OffsetDateTime::class.java, id)
        assertThat(lastUsedAt()).isNull()

        // When
        val first = mcpRequest(token).initializeMcp()
        val firstAt = lastUsedAt()
        val second = mcpRequest(token).initializeMcp()
        val secondAt = lastUsedAt()
        jdbc.update("UPDATE agent_tokens SET last_used_at_utc = now() - interval '6 minutes' WHERE id = ?", id)
        val stale = lastUsedAt()!!
        val third = mcpRequest(token).initializeMcp()

        // Then
        assertAll(
            { assertThat(listOf(first.statusCode, second.statusCode, third.statusCode)).containsExactly(200, 200, 200) },
            { assertThat(firstAt).isNotNull().isEqualTo(secondAt) },
            { assertThat(lastUsedAt()).isAfter(stale) },
        )
    }

    @Test
    @DisplayName("화면용 API는 로그인 쿠키를 받고 공개 글 목록은 만료된 쿠키에 401을 준다")
    fun getUserAndPosts_loginCookies_preservesAuthentication() {
        // Given
        val expired = JwtTokenProvider(properties.copy(accessTokenExpireMs = -10000)).accessTokenOf(operator)

        // When
        val me = jwt.requestAs(operator).get("/api/users/me")
        val posts = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, expired).get("/open-api/posts")

        // Then
        me.then().statusCode(200)
        posts.then().statusCode(401).body("status", equalTo(3003))
    }
}
