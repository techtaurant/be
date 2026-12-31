package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcpRequest
import com.techtaurant.mainserver.agent.postMcp
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("MCP 도구의 범위와 실행 결과")
@Import(McpReadToolIntegrationTest.TestTools::class)
class McpReadToolIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired
    @Qualifier("readProbe")
    private lateinit var probe: ProbeTool

    private val mapper = jacksonObjectMapper()
    private val operator by lazy { users.saveTestUser() }

    @Test
    @DisplayName("토큰 범위에 맞는 도구만 보이고 읽기 도구에는 읽기 전용 표시가 있다")
    fun listTools_readAndDraftTokens_showsOnlyGrantedTools() {
        // Given
        val read = createToken()
        val draft = createToken(AgentTokenScope.DRAFT)

        // When
        val readList = mcpRequest(read).postMcp("tools/list")
        val draftList = mcpRequest(draft).postMcp("tools/list")

        // Then
        val probes = "result.tools.findAll { it.name in ['test_read', 'test_draft'] }"
        assertAll(
            {
                readList.then().statusCode(200).body("$probes.name", contains("test_read"))
                    .body("$probes.annotations.readOnlyHint", contains(true))
            },
            { draftList.then().statusCode(200).body("$probes.name", contains("test_draft")) },
        )
    }

    @Test
    @DisplayName("초안 토큰으로 읽기 도구를 직접 호출하면 실행하지 않고 13021을 준다")
    fun callTool_missingReadScope_rejectsBeforeExecution() {
        // Given
        val draft = createToken(AgentTokenScope.DRAFT)
        val before = probe.calls.get()

        // When
        val response = call(draft)

        // Then
        assertThat(probe.calls.get()).isEqualTo(before)
        val error = mapper.readTree(response.resultText(true))
        assertThat(error.path("status").intValue()).isEqualTo(13021)
        assertThat(error.path("message").asText()).isNotBlank()
    }

    @ParameterizedTest
    @ValueSource(strings = ["api", "unexpected"])
    @DisplayName("서비스 오류는 코드와 번역 문구로 돌려주고 내부 예외 정보는 숨긴다")
    fun callTool_exception_returnsOnlyPublicError(mode: String) {
        // Given
        val token = createToken()

        // When
        val response = call(token, mapOf("mode" to mode))

        // Then
        assertThat(response.asString().contains(token)).isFalse()
        assertThat(response.asString()).doesNotContain("private-detail", "SELECT", "agent_tokens", "IllegalStateException", "ApiException")
        val error = mapper.readTree(response.resultText(true))
        assertThat(error.path("status").intValue()).isEqualTo(if (mode == "api") 12001 else 500)
        assertThat(error.path("message").asText()).isEqualTo(if (mode == "api") "Room not found" else "Server Error")
    }

    @Test
    @DisplayName("입력 스키마에 없는 필드는 SDK가 실행 전에 거절하고 상태 코드 없는 설명을 준다")
    fun callTool_unknownArgument_rejectsBeforeExecution() {
        // Given
        val token = createToken()
        val valid = call(token)
        val before = probe.calls.get()

        // When
        val response = call(token, mapOf("unexpected" to true))

        // Then
        assertThat(probe.calls.get()).isEqualTo(before)
        valid.resultText(false)
        assertThat(response.resultText(true)).isNotBlank().doesNotContain("\"status\"")
    }

    @ParameterizedTest
    @ValueSource(strings = ["unrestricted", "some", "deleted"])
    @DisplayName("도구에 전달되는 허용 방은 제한 없음, 일부 허용, 허용한 방이 모두 삭제된 경우를 구별한다")
    fun callTool_roomRestrictions_passesAllowedRoomIds(restriction: String) {
        // Given
        tags.saveTestRoom("다른 방")
        val rooms = List(2) { tags.saveTestRoom("허용 방 $it").id!! }
        val token = createToken(roomIds = if (restriction == "unrestricted") emptyList() else rooms)
        if (restriction == "deleted") rooms.forEach { jdbc.update("DELETE FROM tags WHERE id = ?", it) }

        // When
        val response = call(token)

        // Then
        val result = mapper.readTree(response.resultText(false))
        assertThat(result.required("unrestricted").booleanValue()).isEqualTo(restriction == "unrestricted")
        val expected = if (restriction == "some") rooms.map(UUID::toString) else emptyList()
        assertThat(result.required("rooms").map { it.asText() }).containsExactlyInAnyOrderElementsOf(expected)
    }

    private fun createToken(
        scope: AgentTokenScope = AgentTokenScope.READ,
        roomIds: List<UUID> = emptyList(),
    ): String {
        val body =
            mapOf(
                "name" to "test",
                "accountUserId" to operator.id,
                "scopes" to listOf(scope.name),
                "expiryDays" to 90,
                "roomIds" to roomIds,
            )
        return jwt.requestAs(operator).contentType("application/json").body(body).post("/api/agent-tokens")
            .then().statusCode(201).extract().path("data.token")
    }

    private fun call(
        token: String,
        arguments: Map<String, Any> = emptyMap(),
    ): Response =
        mcpRequest(token).header("Accept-Language", "en")
            .postMcp("tools/call", mapOf("name" to "test_read", "arguments" to arguments))

    private fun Response.resultText(isError: Boolean): String =
        then().statusCode(200).body("result.isError", equalTo(isError))
            .body("result.content.type", contains("text")).extract().path("result.content[0].text")

    @TestConfiguration(proxyBeanMethods = false)
    class TestTools {
        @Bean fun readProbe() = ProbeTool("test_read", AgentTokenScope.READ)

        @Bean fun draftProbe() = ProbeTool("test_draft", AgentTokenScope.DRAFT)
    }

    class ProbeTool(
        override val name: String,
        override val requiredScope: AgentTokenScope,
    ) : AgentTool {
        val calls = AtomicInteger()
        override val description = "시험용 도구"
        override val inputSchema =
            mapOf(
                "type" to "object",
                "properties" to mapOf("mode" to mapOf("type" to "string")),
                "additionalProperties" to false,
            )

        override fun execute(
            token: AuthenticatedAgentToken,
            arguments: Map<String, Any?>,
        ): Any {
            calls.incrementAndGet()
            return when (arguments["mode"]) {
                "api" -> throw ApiException(RoomStatus.ROOM_NOT_FOUND, "private-detail")
                "unexpected" -> error("private-detail SELECT * FROM agent_tokens")
                else -> mapOf("unrestricted" to (token.allowedRoomIds == null), "rooms" to token.allowedRoomIds.orEmpty())
            }
        }
    }
}
