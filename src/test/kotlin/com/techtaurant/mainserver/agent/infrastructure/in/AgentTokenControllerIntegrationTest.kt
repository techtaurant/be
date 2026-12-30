package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.agent.saveTestAgentToken
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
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

@DisplayName("에이전트 토큰 만들기")
@ExtendWith(OutputCaptureExtension::class)
class AgentTokenControllerIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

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

    private fun createAgentToken(
        accountUserId: UUID = operator.id!!,
        name: String = " tool ",
        scopes: List<String> = listOf("READ"),
        days: Int = 90,
        requester: User? = operator,
    ): Response {
        val body = mapOf("name" to name, "accountUserId" to accountUserId, "scopes" to scopes, "expiryDays" to days)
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
