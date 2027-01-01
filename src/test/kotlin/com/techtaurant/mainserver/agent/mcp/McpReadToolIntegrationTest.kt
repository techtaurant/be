package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.callMcpTool
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcpClient
import com.techtaurant.mainserver.agent.mcpRequest
import com.techtaurant.mainserver.agent.postMcp
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.modelcontextprotocol.spec.McpSchema.CallToolResult
import io.modelcontextprotocol.spec.McpSchema.TextContent
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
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
import org.springframework.test.context.TestPropertySource
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

private const val CLIENT_URL = "https://client.example.test"

@DisplayName("MCP 도구의 범위와 실행 결과")
@TestPropertySource(properties = ["app.client-base-url=$CLIENT_URL"])
@Import(McpReadToolIntegrationTest.TestTools::class)
class McpReadToolIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var members: RoomMemberRepository

    @Autowired private lateinit var messages: MessageRepository

    @Autowired private lateinit var posts: PostRepository

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var sql: SqlStatementCounter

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

    @Test
    @DisplayName("초안 토큰에는 방 목록 도구가 보이지 않고 직접 호출해도 13021을 준다")
    fun listRooms_draftOnly_hidesToolAndRejectsCall() {
        // Given
        val token = createToken(AgentTokenScope.DRAFT)

        // When
        val tools = mcpRequest(token).postMcp("tools/list")
        val response = callRooms(token)

        // Then
        assertThat(tools.then().statusCode(200).extract().path<List<String>>("result.tools.name")).doesNotContain("list_rooms")
        assertThat(mapper.readTree(response.resultText(true)).required("status").intValue()).isEqualTo(13021)
    }

    @Test
    @DisplayName("쓰기 제한과 관계없이 공개 방을 보여 주고 허용한 방에만 쓰기 가능 표시를 한다")
    fun listRooms_restrictedToken_marksOnlyAllowedRoomWritable() {
        // Given
        val allowed = tags.saveTestRoom("Kotlin")
        val other = tags.saveTestRoom("Java")
        tags.saveTestRoom("참여자와 글이 없는 방")
        members.saveTestRoomMember(allowed, operator)
        members.saveTestRoomMember(other, operator)
        jdbc.update("UPDATE tags SET description = '코틀린 이야기' WHERE id = ?", allowed.id)
        val token = createToken(roomIds = listOf(allowed.id!!))

        // When
        val page = listRooms(token)

        // Then
        assertThat(page.fieldNames().asSequence().toList()).containsExactlyInAnyOrder("rooms", "nextCursor")
        assertThat(page.required("nextCursor").isNull).isTrue()

        fun expected(
            id: UUID,
            name: String,
            description: String?,
            writable: Boolean,
        ) = mapper.valueToTree<JsonNode>(
            mapOf(
                "id" to id,
                "name" to name,
                "description" to description,
                "memberCount" to 1,
                "isWritable" to writable,
                "url" to "$CLIENT_URL/rooms/$id",
                "recentMessages" to emptyList<Any>(),
            ),
        )
        assertThat(page.required("rooms").toList()).containsExactlyInAnyOrder(
            expected(allowed.id!!, allowed.name, "코틀린 이야기", true),
            expected(other.id!!, other.name, null, false),
        )
    }

    @Test
    @DisplayName("방마다 삭제와 비공개 글을 제외한 최근 메시지 세 개를 최신순으로 요약하고 대화 주소를 준다")
    fun listRooms_twoRooms_returnsLatestThreeVisibleSummariesPerRoom() {
        // Given
        val first = tags.saveTestRoom("첫 방")
        val second = tags.saveTestRoom("둘째 방")
        val author = users.saveTestUser(name = "작성자")
        val time = Instant.parse("2026-12-01T10:00:00Z")
        val post = posts.save(Post("글 제목", "글 본문", author))
        val hidden = posts.save(Post("비공개", "본문", operator, status = PostStatusEnum.PRIVATE))
        val link = links.save(Link("링크 제목", "https://example.com", "링크 설명"))
        val prefix = "가".repeat(200)
        val both = listOf(first, second)
        repeat(2) { messages.saveTestRoomMessage(both, author, "오래된 메시지", time.minusSeconds(it + 1L)) }
        messages.saveTestRoomMessage(listOf(first), author, "첫 방 본문", time)
        messages.saveTestRoomMessage(listOf(first), author, prefix + "잘릴 부분", time.plusSeconds(1))
        val latest = messages.saveTestRoomMessage(listOf(first), author, "대표 본문", time.plusSeconds(2), MessageKind.POST, post.id)
        messages.saveTestRoomMessage(listOf(second), author, "", time)
        messages.saveTestRoomMessage(listOf(second), author, "", time.plusSeconds(1), MessageKind.LINK, linkId = link.id)
        messages.saveTestRoomMessage(listOf(second), author, "직접 쓴 글", time.plusSeconds(2), MessageKind.LINK, linkId = link.id)
        val deleted = messages.saveTestRoomMessage(both, author, "삭제됨", time.plusSeconds(3))
        jdbc.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", deleted)
        messages.saveTestRoomMessage(both, operator, "비공개 글", time.plusSeconds(4), MessageKind.POST, hidden.id)

        // When
        val rooms = listRooms(createToken()).required("rooms")

        // Then
        fun recent(id: UUID?) = rooms.single { it["id"].asText() == id.toString() }.required("recentMessages")
        assertThat(rooms.all { it.required("isWritable").asBoolean() }).isTrue()
        assertThat(recent(first.id).map { it["summary"].asText() }).containsExactly("글 제목", prefix, "첫 방 본문")
        assertThat(recent(second.id).map { it["summary"].asText() }).containsExactly("직접 쓴 글", "링크 제목", "")
        val message = recent(first.id).first()
        assertThat(message.fieldNames().asSequence().toList())
            .containsExactlyInAnyOrder("id", "kind", "authorName", "summary", "createdAt", "url")
        assertThat(message["id"].asText()).isEqualTo(latest.toString())
        assertThat(message["kind"].asText()).isEqualTo("POST")
        assertThat(message["authorName"].asText()).isEqualTo(author.name)
        assertThat(Instant.parse(message["createdAt"].asText())).isEqualTo(time.plusSeconds(2))
        assertThat(message["url"].asText()).isEqualTo("$CLIENT_URL/rooms/${first.id}?focus=$latest")
    }

    @Test
    @DisplayName("방 이름 일부로 검색하고 커서로 한 개씩 이어 읽는다")
    fun listRooms_keywordAndCursor_returnsOnlyMatchingRoomsOnce() {
        // Given
        val token = createToken()
        listOf("Kotlin", "Kotlin JVM", "Spring").forEach { members.saveTestRoomMember(tags.saveTestRoom(it), operator) }
        val args = mapOf("keyword" to " #KOT ", "size" to 1)

        // When
        val first = listRooms(token, args)
        val second = listRooms(token, args + ("cursor" to first.required("nextCursor").textValue()))

        // Then
        val names = listOf(first, second).map { it.required("rooms").single()["name"].asText() }
        assertThat(names).containsExactlyInAnyOrder("Kotlin", "Kotlin JVM")
        assertThat(second.required("nextCursor").isNull).isTrue()
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 51])
    @DisplayName("방 목록 크기가 1에서 50 사이가 아니면 입력 스키마가 거절한다")
    fun listRooms_sizeOutsideRange_returnsSchemaError(size: Int) {
        // Given
        val token = createToken()

        // When
        val response = callRooms(token, mapOf("size" to size))

        // Then
        assertThat(response.resultText(true)).isNotBlank().doesNotContain("\"status\"")
    }

    @Test
    @DisplayName("기본 20개를 반환하고 최근 메시지가 있는 방을 1개에서 50개로 늘려도 SQL 수는 같다")
    fun listRooms_moreRooms_keepsStatementCount() {
        // Given
        val token = createToken()
        repeat(50) {
            messages.saveTestRoomMessage(listOf(tags.saveTestRoom("방 $it")), operator, "메시지 $it", Instant.now())
        }

        fun count(size: Int) =
            sql.countStatements {
                val rooms = listRooms(token, mapOf("size" to size)).required("rooms")
                assertThat(rooms.size()).isEqualTo(size)
                assertThat(rooms.all { it.required("recentMessages").size() == 1 }).isTrue()
            }

        // When
        val page = listRooms(token)
        val single = count(1)
        val many = count(50)

        // Then
        assertThat(page.required("rooms").size()).isEqualTo(20)
        assertThat(many).isPositive().isEqualTo(single)
    }

    @Test
    @DisplayName("MCP 클라이언트는 읽기 토큰으로만 방 목록과 링크 찾기를 읽기 전용으로 보고 두 결과를 읽는다")
    fun listTools_readAndDraftClients_exposesBothReadToolsOnlyToReaders() {
        // Given
        val draft = createToken(AgentTokenScope.DRAFT)
        val read = createToken()
        val names = setOf("list_rooms", "find_link")

        // When
        val draftTools =
            mcpClient(getBaseUrl(), draft).use { client ->
                client.initialize()
                client.listTools().tools().map { it.name() }
            }
        mcpClient(getBaseUrl(), read).use { client ->
            client.initialize()
            val tools = client.listTools().tools().filter { it.name() in names }
            val rooms = client.callMcpTool("list_rooms")

            // Then
            assertThat(draftTools).doesNotContainAnyElementsOf(names)
            assertThat(rooms.readResult().required("rooms").isArray).isTrue()
            assertAll(
                {
                    assertThat(tools.map { it.name() }).containsExactlyInAnyOrderElementsOf(names)
                    assertThat(tools.map { it.annotations()?.readOnlyHint() }).containsExactly(true, true)
                },
                {
                    val result = client.callMcpTool("find_link", mapOf("url" to "https://example.com/new"))
                    assertThat(result.readResult().required("isRegistered")).isEqualTo(mapper.nodeFactory.booleanNode(false))
                },
            )
        }
    }

    @Test
    @DisplayName("추적 매개변수가 붙은 주소로 등록된 링크를 찾으면 정규 주소와 대화 주소를 받는다")
    fun findLink_registeredUrlWithTracking_returnsConversationUrl() {
        // Given
        val canonical = "https://example.com/a"
        val link = links.save(Link("등록한 링크", "https://www.example.com/a/", "요약", canonicalUrl = canonical))
        val token = createToken()

        // When
        val response = callFindLink(token, mapOf("url" to "https://www.example.com/a?utm_source=x"))

        // Then
        val expected =
            mapOf(
                "isRegistered" to true,
                "canonicalUrl" to canonical,
                "link" to
                    mapOf(
                        "id" to link.id,
                        "title" to link.title,
                        "canonicalUrl" to canonical,
                        "conversationUrl" to "$CLIENT_URL/links/${link.id}",
                    ),
            )
        assertThat(mapper.readTree(response.resultText(false))).isEqualTo(mapper.valueToTree<JsonNode>(expected))
    }

    @Test
    @DisplayName("정규 주소가 등록되지 않았으면 원래 주소가 같아도 미등록으로 표시하고 링크 없이 정규 주소를 준다")
    fun findLink_unregisteredCanonicalUrl_returnsNullLink() {
        // Given
        val url = "http://www.example.com/new/?utm_source=x"
        links.save(Link("정규 주소가 없는 링크", url, "요약"))
        val token = createToken()

        // When
        val response = callFindLink(token, mapOf("url" to url))

        // Then
        val expected = mapOf("isRegistered" to false, "canonicalUrl" to "https://example.com/new", "link" to null)
        assertThat(mapper.readTree(response.resultText(false))).isEqualTo(mapper.valueToTree<JsonNode>(expected))
    }

    @Test
    @DisplayName("메일 주소로 링크를 찾으면 6011과 등록할 수 없다는 문구를 받는다")
    fun findLink_mailtoUrl_returnsInvalidLinkError() {
        // Given
        val token = createToken()

        // When
        val response = callFindLink(token, mapOf("url" to "mailto:a@example.org"))

        // Then
        val error = mapper.readTree(response.resultText(true))
        assertThat(error.required("status").intValue()).isEqualTo(6011)
        assertThat(error.required("message").textValue()).isEqualTo("This link URL cannot be registered")
    }

    @Test
    @DisplayName("초안 토큰으로 링크 찾기를 직접 호출하면 13021을 받는다")
    fun findLink_draftOnly_rejectsDirectCall() {
        // Given
        val token = createToken(AgentTokenScope.DRAFT)

        // When
        val response = callFindLink(token, mapOf("url" to "https://example.com/a"))

        // Then
        assertThat(mapper.readTree(response.resultText(true)).required("status").intValue()).isEqualTo(13021)
    }

    @Test
    @DisplayName("링크 찾기에 주소가 빠지거나 다른 입력이 있으면 스키마가 거절한다")
    fun findLink_missingUrlOrExtraArgument_returnsSchemaError() {
        // Given
        val token = createToken()

        // When
        val missing = callFindLink(token, emptyMap())
        val extra = callFindLink(token, mapOf("url" to "https://example.com/a", "unexpected" to true))

        // Then
        assertAll(
            { assertThat(missing.resultText(true)).isNotBlank().doesNotContain("\"status\"") },
            { assertThat(extra.resultText(true)).isNotBlank().doesNotContain("\"status\"") },
        )
    }

    private fun CallToolResult.readResult(): JsonNode {
        assertThat(isError()).isFalse()
        return mapper.readTree((content().single() as TextContent).text())
    }

    private fun callFindLink(
        token: String,
        arguments: Map<String, Any>,
    ): Response =
        mcpRequest(token).header("Accept-Language", "en")
            .postMcp("tools/call", mapOf("name" to "find_link", "arguments" to arguments))
            .then().statusCode(200).body("error", nullValue()).extract().response()

    private fun callRooms(
        token: String,
        arguments: Map<String, Any> = emptyMap(),
    ): Response = mcpRequest(token).postMcp("tools/call", mapOf("name" to "list_rooms", "arguments" to arguments))

    private fun listRooms(
        token: String,
        arguments: Map<String, Any> = emptyMap(),
    ): JsonNode = mapper.readTree(callRooms(token, arguments).resultText(false))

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
