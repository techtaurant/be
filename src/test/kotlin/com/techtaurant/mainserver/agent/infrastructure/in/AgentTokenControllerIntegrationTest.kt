package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.agent.saveTestAgentToken
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

@DisplayName("에이전트 토큰 만들기와 목록 조회, 폐기")
@ExtendWith(OutputCaptureExtension::class)
class AgentTokenControllerIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var tagRepository: TagRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var sqlStatementCounter: SqlStatementCounter

    private val operator by lazy { userRepository.saveTestUser() }
    private val tokenPattern = Regex("bz_live_[0-9a-f]{32}")

    @AfterEach
    fun assertNoTokenInLogs(output: CapturedOutput) {
        assertThat(tokenPattern.containsMatchIn(output.all)).describedAs("로그에 남은 토큰 원문").isFalse()
    }

    @Test
    @DisplayName("내 계정의 읽기와 초안 쓰기 토큰은 90일 뒤에 만료되고 원문은 응답에만 있다")
    fun createAgentToken_ownAccount_returnsTokenAndStoresHash() {
        // Given
        val validity = Duration.ofDays(90)
        val requestedAt = Instant.now()

        // When
        val response = createAgentToken(scopes = listOf("READ", "DRAFT"))

        // Then
        val data = response.then().statusCode(201).extract().jsonPath()
        val token = data.getString("data.token")
        assertThat(tokenPattern.matches(token)).isTrue()
        val id = UUID.fromString(data.getString("data.id"))
        val row = jdbc.queryForMap("SELECT * FROM agent_tokens WHERE id = ?", id)
        assertThat(row.values.filterNotNull().any { token in it.toString() }).isFalse()
        assertThat(row).containsEntry("account_user_id", operator.id).containsEntry("name", "tool")
            .containsEntry("token_prefix", token.take(12)).containsEntry("token_hash", jwtTokenProvider.hashToken(token))
            .containsEntry("can_read", true).containsEntry("can_draft", true)
            .containsEntry("can_reply", false).containsEntry("can_publish", false)
        val expiry = jdbc.queryForObject("SELECT expires_at_utc FROM agent_tokens WHERE id = ?", OffsetDateTime::class.java, id)
        assertThat(expiry!!.toInstant()).isBetween(requestedAt.plus(validity), Instant.now().plus(validity))
    }

    @Test
    @DisplayName("내 에이전트에 읽기를 두 번 지정하면 읽기 범위 하나만 저장한다")
    fun createAgentToken_duplicateRead_savesOnlyRead() {
        // Given
        val agent = userRepository.saveTestAgent(jdbc, operator)

        // When
        val response = createAgentToken(agent.id!!, scopes = listOf("READ", "READ"))

        // Then
        response.then().statusCode(201)
        val row = jdbc.queryForMap("SELECT * FROM agent_tokens")
        assertThat(row).containsEntry("account_user_id", agent.id).containsEntry("can_read", true)
            .containsEntry("can_draft", false).containsEntry("can_reply", false).containsEntry("can_publish", false)
    }

    @Test
    @DisplayName("로그인하지 않으면 토큰을 만들 수 없다")
    fun createAgentToken_anonymous_returnsUnauthorized() {
        // Given
        val accountId = operator.id!!

        // When
        val response = createAgentToken(accountId, requester = null)

        // Then
        response.assertError(401, 3008)
    }

    @ParameterizedTest
    @ValueSource(strings = ["user", "agent", "missing"])
    @DisplayName("다른 사람과 그 에이전트, 없는 계정은 모두 찾을 수 없다고 답한다")
    fun createAgentToken_unownedAccount_returnsNotFound(target: String) {
        // Given
        val other = userRepository.saveTestUser()
        val id =
            when (target) {
                "user" -> other.id!!
                "agent" -> userRepository.saveTestAgent(jdbc, other).id!!
                else -> UUID.randomUUID()
            }

        // When
        val response = createAgentToken(id)

        // Then
        response.assertError(404, 13001)
        assertThat(jdbc.queryForList("SELECT id FROM agent_tokens")).isEmpty()
    }

    @ParameterizedTest
    @CsvSource("'   ',READ,90", "12345678901234567890123456789012345678901,READ,90", "tool,,90", "tool,READ,60")
    @DisplayName("이름이 공백뿐이거나 41자, 범위가 비어 있거나 만료일이 60일이면 토큰을 저장하지 않는다")
    fun createAgentToken_invalidRequest_rejectsWithoutSaving(
        name: String,
        scope: String?,
        days: Int,
    ) {
        // Given
        val scopes = listOfNotNull(scope)

        // When
        val response = createAgentToken(name = name, scopes = scopes, days = days)

        // Then
        response.assertError(400, 400)
        assertThat(jdbc.queryForList("SELECT id FROM agent_tokens")).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["revoked_at_utc", "expires_at_utc"])
    @DisplayName("내 계정과 두 에이전트의 토큰만 합쳐 20개까지 허용하고 하나가 폐기되거나 만료되면 다시 허용한다")
    fun createAgentToken_twentyActiveTokens_allowsAnotherAfterRevocationOrExpiry(column: String) {
        // Given
        val firstAgent = userRepository.saveTestAgent(jdbc, operator)
        val secondAgent = userRepository.saveTestAgent(jdbc, operator)
        repeat(7) { jdbc.saveTestAgentToken(operator) }
        repeat(6) { jdbc.saveTestAgentToken(firstAgent) }
        repeat(6) { jdbc.saveTestAgentToken(secondAgent) }

        val other = userRepository.saveTestUser()
        jdbc.saveTestAgentToken(other)
        jdbc.saveTestAgentToken(userRepository.saveTestAgent(jdbc, other))

        // When
        val twentieth = createAgentToken(secondAgent.id!!).then().statusCode(201).extract().path<String>("data.id")
        val rejectedForOperator = createAgentToken()
        val rejectedForAgent = createAgentToken(firstAgent.id!!)
        jdbc.update("UPDATE agent_tokens SET $column = now() - interval '1 second' WHERE id = ?", UUID.fromString(twentieth))
        val accepted = createAgentToken()

        // Then
        rejectedForOperator.assertError(409, 13011)
        rejectedForAgent.assertError(409, 13011)
        accepted.then().statusCode(201)
    }

    @Test
    @DisplayName("DB는 지정한 범위가 하나도 없는 토큰을 거절한다")
    fun insertAgentToken_noScope_violatesCheckConstraint() {
        // Given
        val account = operator

        // When
        val error = catchThrowable { jdbc.saveTestAgentToken(account, canRead = false) }

        // Then
        assertThat(error).isInstanceOf(DataIntegrityViolationException::class.java).hasMessageContaining("ck_agent_tokens_has_scope")
    }

    @Test
    @DisplayName("방 두 개를 고르면 목록에 쓰기 제한이 표시되고 중복된 방은 한 번만 이름순으로 나온다")
    fun createAgentToken_selectedRooms_returnsDistinctRoomsByName() {
        // Given
        val postgres = tagRepository.saveTestRoom("PostgreSQL")
        val kotlin = tagRepository.saveTestRoom("Kotlin")
        val roomIds = listOf(postgres.id!!, kotlin.id!!, postgres.id!!)

        // When
        val id = createTokenWithRooms(roomIds)
        val item = getAgentTokens().path<List<Map<String, Any?>>>("data").single()

        // Then
        val rooms = listOf(kotlin, postgres).map { mapOf("id" to it.id.toString(), "name" to it.name) }
        assertThat(item).containsEntry("id", id).containsEntry("isRoomRestricted", true).containsEntry("rooms", rooms)
        val tokenId = UUID.fromString(id)
        val saved = jdbc.queryForList("SELECT tag_id FROM agent_token_rooms WHERE agent_token_id = ?", UUID::class.java, tokenId)
        assertThat(saved).containsExactlyInAnyOrder(kotlin.id!!, postgres.id!!)
    }

    @Test
    @DisplayName("에이전트 토큰 생성 문서에서 방 ID 목록만 생략할 수 있다")
    fun apiDocs_createAgentToken_onlyRoomIdsAreOptional() {
        // When
        val docs = given().get("/v3/api-docs").then().statusCode(200).extract().asString()

        // Then
        val schema = jacksonObjectMapper().readTree(docs).at("/components/schemas/CreateAgentTokenRequest")
        assertThat(schema.path("properties").has("roomIds")).isTrue()
        assertThat(schema.path("required").map { it.asText() }).containsExactlyInAnyOrder("name", "accountUserId", "scopes", "expiryDays")
        val roomIds = schema.at("/properties/roomIds")
        val items = roomIds.path("items")
        assertAll(
            { assertThat(roomIds.path("maxItems").numberValue()).isEqualTo(50) },
            {
                assertThat(roomIds.path("description").textValue())
                    .isEqualTo("글과 메시지를 쓸 방 ID 목록. 생략하거나 비우면 모든 방에 쓸 수 있고, 같은 방은 한 번만 저장합니다.")
            },
            { assertThat(items.path("format").textValue()).isEqualTo("uuid") },
            { assertThat(items.path("description").textValue()).isEqualTo("방 ID") },
            { assertThat(items.path("example").textValue()).isEqualTo("01234567-89ab-cdef-0123-456789abcdef") },
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("방을 보내지 않거나 빈 배열을 보내면 모든 방에 쓸 수 있고 목록의 방 배열은 비어 있다")
    fun createAgentToken_omittedOrEmptyRoomIds_returnsUnrestrictedToken(omitRoomIds: Boolean) {
        // Given
        val roomIds = if (omitRoomIds) null else emptyList<UUID>()

        // When
        val id = createTokenWithRooms(roomIds)
        val item = getAgentTokens().path<List<Map<String, Any?>>>("data").single()

        // Then
        assertThat(item).containsEntry("id", id).containsEntry("isRoomRestricted", false).containsEntry("rooms", emptyList<Any>())
    }

    @Test
    @DisplayName("선택한 방 중 하나라도 없으면 방을 찾을 수 없다고 답하고 토큰을 저장하지 않는다")
    fun createAgentToken_unknownRoomIncluded_returnsNotFoundWithoutSaving() {
        // Given
        val roomIds = listOf(tagRepository.saveTestRoom().id!!, UUID.randomUUID())

        // When
        val response = createAgentToken(roomIds = roomIds)

        // Then
        assertAll(
            { response.assertError(404, 12001) },
            { assertThat(jdbc.queryForList("SELECT id FROM agent_tokens")).isEmpty() },
        )
    }

    @Test
    @DisplayName("선택한 방을 모두 삭제해도 토큰의 쓰기 제한은 유지되고 방 배열만 비어 있다")
    fun getAgentTokens_allSelectedRoomsDeleted_keepsRestriction() {
        // Given
        val roomId = tagRepository.saveTestRoom().id!!
        val id = createTokenWithRooms(listOf(roomId))

        // When
        val deleted = jdbc.update("DELETE FROM tags WHERE id = ?", roomId)
        val item = getAgentTokens().path<List<Map<String, Any?>>>("data").single()

        // Then
        assertThat(deleted).isEqualTo(1)
        assertThat(item).containsEntry("id", id).containsEntry("isRoomRestricted", true).containsEntry("rooms", emptyList<Any>())
        val tokenId = UUID.fromString(id)
        assertThat(jdbc.queryForObject("SELECT is_room_restricted FROM agent_tokens WHERE id = ?", Boolean::class.java, tokenId)).isTrue()
    }

    @Test
    @DisplayName("서로 다른 방 50개는 허용하고 51개는 거절해 먼저 만든 토큰만 남는다")
    fun createAgentToken_fiftyOneRooms_returnsBadRequestWithoutSaving() {
        // Given
        val roomIds = List(51) { tagRepository.saveTestRoom("방 $it").id!! }

        // When
        val acceptedId = UUID.fromString(createTokenWithRooms(roomIds.take(50)))
        val response = createAgentToken(roomIds = roomIds)

        // Then
        assertAll(
            { response.assertError(400, 400) },
            { assertThat(jdbc.queryForList("SELECT id FROM agent_tokens", UUID::class.java)).containsExactly(acceptedId) },
        )
    }

    @Test
    @DisplayName("내 계정과 내 에이전트의 토큰만 최신순으로 보여 주고 각 계정이 에이전트인지 표시한다")
    fun getAgentTokens_mixedOwners_returnsOnlyOwnTokensNewestFirst() {
        // Given
        val ownId = jdbc.saveTestAgentToken(operator)
        jdbc.update("UPDATE agent_tokens SET created_at_utc = now() - interval '1 day' WHERE id = ?", ownId)
        val agent = userRepository.saveTestAgent(jdbc, operator)
        val agentTokenId = jdbc.saveTestAgentToken(agent)
        val other = userRepository.saveTestUser()
        val otherId = jdbc.saveTestAgentToken(other)
        val otherAgentId = jdbc.saveTestAgentToken(userRepository.saveTestAgent(jdbc, other))

        // When
        val response = getAgentTokens()

        // Then
        assertThat(response.path<List<String>>("data.id")).containsExactly(agentTokenId.toString(), ownId.toString())
        assertThat(response.path<List<Boolean>>("data.account.isAgent")).containsExactly(true, false)
        assertThat(response.path<List<Map<String, Any?>>>("data.account"))
            .containsExactly(userSummaryBodyOf(agent) + ("profileImageUrl" to null), userSummaryBodyOf(operator))
        assertThat(response.asString()).doesNotContain(otherId.toString(), otherAgentId.toString())
    }

    @Test
    @DisplayName("목록에는 원문과 token 필드 없이 앞부분만 있고 지정한 범위만 정해진 순서로 나온다")
    fun getAgentTokens_createdToken_returnsPrefixWithoutRawToken() {
        // Given
        val created = createAgentToken(scopes = listOf("PUBLISH", "READ", "REPLY")).then().statusCode(201).extract().jsonPath()
        val token = created.getString("data.token")

        // When
        val response = getAgentTokens()

        // Then
        assertThat(token in response.asString()).isFalse()
        assertThat(response.asString()).doesNotContain("\"token\"", jwtTokenProvider.hashToken(token))
        val item = response.path<List<Map<String, Any?>>>("data").single()
        assertThat(item).containsOnlyKeys(
            "id",
            "name",
            "account",
            "scopes",
            "tokenPrefix",
            "createdAt",
            "lastUsedAt",
            "expiresAt",
            "isRoomRestricted",
            "rooms",
        )
            .containsEntry("id", created.getString("data.id")).containsEntry("name", "tool")
            .containsEntry("tokenPrefix", token.take(12)).containsEntry("lastUsedAt", null)
            .containsEntry("scopes", listOf("READ", "REPLY", "PUBLISH"))
        assertThat(Instant.parse(item["createdAt"] as String)).isBefore(Instant.parse(item["expiresAt"] as String))
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("내 계정이나 내 에이전트의 토큰을 폐기하면 행은 남고 목록에서 빠지며 다시 폐기할 수 없다")
    fun revokeAgentToken_ownedToken_keepsRevokedRowAndRejectsRepeat(forAgent: Boolean) {
        // Given
        val account = if (forAgent) userRepository.saveTestAgent(jdbc, operator) else operator
        val id = jdbc.saveTestAgentToken(account)
        val remainingId = jdbc.saveTestAgentToken(operator)

        // When
        val response = revokeAgentToken(id)

        // Then
        response.then().statusCode(204)
        assertThat(response.asString()).isEmpty()
        assertThat(jdbc.queryForObject("SELECT revoked_at_utc FROM agent_tokens WHERE id = ?", OffsetDateTime::class.java, id)).isNotNull()
        assertThat(getAgentTokens().path<List<String>>("data.id")).containsExactly(remainingId.toString())
        revokeAgentToken(id).assertError(404, 13010)
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("다른 사람과 그 에이전트의 토큰은 폐기하지 않고 없는 토큰과 같은 오류를 준다")
    fun revokeAgentToken_otherOwner_returnsNotFoundWithoutRevoking(forAgent: Boolean) {
        // Given
        val other = userRepository.saveTestUser()
        val account = if (forAgent) userRepository.saveTestAgent(jdbc, other) else other
        val id = jdbc.saveTestAgentToken(account)

        // When
        val response = revokeAgentToken(id)
        val missing = revokeAgentToken(UUID.randomUUID())

        // Then
        response.assertError(404, 13010)
        missing.assertError(404, 13010)
        assertThat(response.asString()).isEqualTo(missing.asString()).doesNotContain(id.toString(), account.id.toString())
        assertThat(jdbc.queryForObject("SELECT revoked_at_utc IS NULL FROM agent_tokens WHERE id = ?", Boolean::class.java, id)).isTrue()
    }

    @Test
    @DisplayName("만료된 토큰도 목록에 마지막 사용 시각과 과거의 만료 시각이 나온다")
    fun getAgentTokens_expiredToken_returnsPastExpiry() {
        // Given
        val id = jdbc.saveTestAgentToken(operator)
        val lastUsedAt = OffsetDateTime.now().minusDays(2).withNano(0)
        jdbc.update(
            "UPDATE agent_tokens SET created_at_utc = ?, last_used_at_utc = ?, expires_at_utc = ? WHERE id = ?",
            lastUsedAt.minusDays(29),
            lastUsedAt,
            lastUsedAt.plusDays(1),
            id,
        )

        // When
        val response = getAgentTokens()

        // Then
        assertThat(response.path<List<String>>("data.id")).containsExactly(id.toString())
        assertThat(Instant.parse(response.path<String>("data[0].lastUsedAt"))).isEqualTo(lastUsedAt.toInstant())
        assertThat(Instant.parse(response.path<String>("data[0].expiresAt"))).isBefore(Instant.now())
    }

    @Test
    @DisplayName("토큰 한 개와 여러 계정의 토큰 20개를 조회할 때 SQL 실행 횟수가 같다")
    fun getAgentTokens_moreTokens_executesSameStatementCount() {
        // Given
        jdbc.saveTestAgentToken(operator)
        val agents = List(3) { userRepository.saveTestAgent(jdbc, operator) }

        // When
        val one = sqlStatementCounter.countStatements { assertThat(getAgentTokens().path<List<Any>>("data")).hasSize(1) }
        repeat(19) { jdbc.saveTestAgentToken(agents[it % agents.size]) }
        val twenty = sqlStatementCounter.countStatements { assertThat(getAgentTokens().path<List<Any>>("data")).hasSize(20) }

        // Then
        assertThat(one).isPositive().isEqualTo(twenty)
    }

    @Test
    @DisplayName("토큰마다 다른 방을 지정해도 한 개와 20개의 목록 조회 SQL 횟수가 같고 각 토큰의 방만 나온다")
    fun getAgentTokens_differentRoomsPerToken_executesSameStatementCount() {
        // Given
        val roomsByToken = mutableMapOf<String, List<Map<String, String>>>()

        fun createTokenForRoom(index: Int) {
            val room = tagRepository.saveTestRoom("방 $index")
            val id = createTokenWithRooms(listOf(room.id!!))
            roomsByToken[id] = listOf(mapOf("id" to room.id.toString(), "name" to room.name))
        }
        createTokenForRoom(0)

        // When
        val one = sqlStatementCounter.countStatements { assertThat(getAgentTokens().path<List<Any>>("data")).hasSize(1) }
        (1..19).forEach { createTokenForRoom(it) }
        lateinit var items: List<Map<String, Any?>>
        val twenty = sqlStatementCounter.countStatements { items = getAgentTokens().path("data") }

        // Then
        assertThat(one).isPositive().isEqualTo(twenty)
        assertThat(items).hasSize(20)
        assertThat(items.associate { it["id"] to it["rooms"] }).isEqualTo(roomsByToken)
    }

    @Test
    @DisplayName("로그인하지 않으면 토큰 목록 조회와 폐기를 할 수 없다")
    fun getAndRevokeAgentTokens_anonymous_returnsUnauthorized() {
        // Given
        val id = jdbc.saveTestAgentToken(operator)

        // When
        val list = jwtTokenProvider.requestAs(null).get("/api/agent-tokens")
        val revoke = jwtTokenProvider.requestAs(null).delete("/api/agent-tokens/{tokenId}", id)

        // Then
        list.assertError(401, 3008)
        revoke.assertError(401, 3008)
    }

    private fun getAgentTokens(): Response =
        jwtTokenProvider.requestAs(operator).get("/api/agent-tokens").then().statusCode(200).extract().response()

    private fun revokeAgentToken(id: UUID): Response = jwtTokenProvider.requestAs(operator).delete("/api/agent-tokens/{tokenId}", id)

    private fun createTokenWithRooms(roomIds: List<UUID>?): String =
        createAgentToken(roomIds = roomIds).then().statusCode(201).extract().path("data.id")

    private fun createAgentToken(
        accountUserId: UUID = operator.id!!,
        name: String = " tool ",
        scopes: List<String> = listOf("READ"),
        days: Int = 90,
        roomIds: List<UUID>? = null,
        requester: User? = operator,
    ): Response {
        val body = mutableMapOf<String, Any>("name" to name, "accountUserId" to accountUserId, "scopes" to scopes, "expiryDays" to days)
        if (roomIds != null) body["roomIds"] = roomIds
        return jwtTokenProvider.requestAs(requester).contentType("application/json").body(body).post("/api/agent-tokens")
    }

    private fun Response.assertError(
        httpStatus: Int,
        status: Int,
    ) {
        then().statusCode(httpStatus).body("status", equalTo(status))
        assertThat(tokenPattern.containsMatchIn(asString())).isFalse()
    }
}
