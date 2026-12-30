package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.insertTestAccount
import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("에이전트 계정 만들기와 목록 조회")
class AgentControllerIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

    private val operator by lazy { userRepository.saveTestUser() }
    private val agentsPath = "/api/agents"

    @Test
    @DisplayName("만든 에이전트는 요청자가 운영하며 시스템 계정과 아이디를 갖는다")
    fun createAgent_validName_savesAgentWithOperator() {
        // Given
        val name = "doc-agent"

        // When
        val response = createAgent(name)

        // Then
        val data = response.then().statusCode(201).body("data.name", equalTo(name)).extract().jsonPath()
        val id = UUID.fromString(data.getString("data.id"))
        assertThat(data.getString("data.createdAt")).isNotBlank()
        val row = jdbc.queryForMap("SELECT name, role, operator_user_id, provider, handle FROM users WHERE id = ?", id)
        assertThat(row).containsEntry("name", name).containsEntry("operator_user_id", operator.id)
        assertThat(row["role"].toString()).isEqualTo("AGENT")
        assertThat(row["provider"].toString()).isEqualTo("SYSTEM")
        assertThat(row["handle"].toString()).matches("user-[0-9a-f]{12}")
    }

    @ParameterizedTest
    @CsvSource("' doc-agent ',409,1009", "'   ',400,400", "1234567890123456789012345678901,400,400")
    @DisplayName("이미 쓰는 이름과 공백뿐이거나 31자인 이름을 구별해 거절한다")
    fun createAgent_invalidOrTakenName_returnsError(
        name: String,
        httpStatus: Int,
        status: Int,
    ) {
        // Given
        userRepository.saveTestUser(name = "doc-agent")

        // When
        val response = createAgent(name)

        // Then
        response.then().statusCode(httpStatus).body("status", equalTo(status))
    }

    @Test
    @DisplayName("한 사람이 여섯 번째 에이전트를 만들 수 없다")
    fun createAgent_fiveExistingAgents_returnsConflict() {
        // Given
        repeat(5) { createAgent("agent-$it").then().statusCode(201) }

        // When
        val response = createAgent("sixth")

        // Then
        response.then().statusCode(409).body("status", equalTo(13002))
    }

    @Test
    @DisplayName("운영자에게 만든 순서대로 보이는 에이전트가 다른 사람에게는 보이지 않는다")
    fun getMyAgents_differentOperators_returnsOnlyOwnAgents() {
        // Given
        val other = userRepository.saveTestUser()
        val ids = listOf("z-agent", "a-agent").map { createAgent(it).then().statusCode(201).extract().path<String>("data.id") }

        // When
        val mine = jwtTokenProvider.requestAs(operator).get(agentsPath)
        val theirs = jwtTokenProvider.requestAs(other).get(agentsPath)

        // Then
        mine.then().statusCode(200).body("data.id", equalTo(ids))
        theirs.then().statusCode(200).body("data", equalTo(emptyList<Any>()))
    }

    @Test
    @DisplayName("로그인하지 않으면 에이전트 목록을 볼 수 없다")
    fun getMyAgents_anonymous_returnsUnauthorized() {
        // Given
        val request = jwtTokenProvider.requestAs(null)

        // When
        val response = request.get(agentsPath)

        // Then
        response.then().statusCode(401).body("status", equalTo(3008))
    }

    @ParameterizedTest
    @CsvSource("USER, AGENT", "AGENT, USER")
    @DisplayName("관리자도 사람과 에이전트 사이의 역할을 변경할 수 없다")
    fun updateUserRole_agentRoleChange_keepsOriginalRole(
        original: String,
        requested: String,
    ) {
        // Given
        val admin = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN })
        val target = if (original == "USER") operator else userRepository.saveTestAgent(jdbc, operator)
        val request = jwtTokenProvider.requestAs(admin).contentType("application/json").body(mapOf("role" to requested))

        // When
        val response = request.patch("/admin/users/${target.id}/role")

        // Then
        response.then().statusCode(409).body("status", equalTo(13003))
        assertThat(userRepository.findById(target.id!!).orElseThrow().role.name).isEqualTo(original)
    }

    @ParameterizedTest
    @ValueSource(strings = ["existing-user", "new-user"])
    @DisplayName("개발용 로그인에서 기존 사용자와 신규 사용자 모두 에이전트 역할을 받을 수 없다")
    fun devLogin_agentRole_rejectsWithoutChangingUsers(identifier: String) {
        // Given
        val loginPath = "/open-api/dev/auth/login"
        val credentials = mapOf("identifier" to "existing-user", "password" to "dev-password")
        given().contentType("application/json").body(credentials).post(loginPath).then().statusCode(200)
        val request = credentials + mapOf("identifier" to identifier, "role" to "AGENT")

        // When
        val response = given().contentType("application/json").body(request).post(loginPath)

        // Then
        response.then().statusCode(409).body("status", equalTo(13003))
        assertThat(userRepository.findAll().map { it.identifier to it.role }).containsExactly("existing-user" to UserRole.USER)
    }

    @Test
    @DisplayName("에이전트 역할의 로그인 토큰으로는 목록을 볼 수 없다")
    fun getMyAgents_agentToken_returnsForbidden() {
        // Given
        val agent = userRepository.saveTestAgent(jdbc, operator)

        // When
        val response = jwtTokenProvider.requestAs(agent).get(agentsPath)

        // Then
        response.then().statusCode(403).body("status", equalTo(3009))
    }

    @ParameterizedTest
    @ValueSource(strings = ["AGENT", "USER"])
    @DisplayName("DB는 운영자가 없는 에이전트와 운영자가 있는 사용자를 거절한다")
    fun insertUser_inconsistentOperator_violatesCheckConstraint(role: String) {
        // Given
        val operatorId = if (role == "USER") requireNotNull(operator.id) else null

        // When
        val error = catchThrowable { jdbc.insertTestAccount(role, operatorId) }

        // Then
        assertThat(error).isInstanceOf(DataIntegrityViolationException::class.java).hasMessageContaining("ck_users_agent_operator")
    }

    @Test
    @DisplayName("에이전트 생성 문서의 409 응답에 이름 중복과 개수 초과 예시가 모두 있다")
    fun apiDocs_createAgent_documentsBothConflicts() {
        // Given
        val examples = "/paths/~1api~1agents/post/responses/409/content/application~1json/examples"

        // When
        val docs = given().get("/v3/api-docs").then().statusCode(200).extract().asString()

        // Then
        assertThat(jacksonObjectMapper().readTree(docs).at(examples).map { it.path("value").path("status").asInt() })
            .contains(1009, 13002)
    }

    private fun createAgent(name: String) =
        jwtTokenProvider.requestAs(operator).contentType("application/json").body(mapOf("name" to name)).post(agentsPath)
}
