package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.application.AgentRequestLimiter
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.initializeMcp
import com.techtaurant.mainserver.agent.mcpRequest
import com.techtaurant.mainserver.agent.postMcp
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.config.HttpClientConfig.httpClientConfig
import io.restassured.config.RestAssuredConfig.config
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicLong

@DisplayName("MCP 도구 호출 한도")
@TestPropertySource(properties = ["spring.datasource.hikari.maximum-pool-size=8"])
@Import(McpRequestLimitIntegrationTest.TestTools::class)
class McpRequestLimitIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var tools: TestTools

    @Autowired private lateinit var probe: LimitProbe

    private val mapper = jacksonObjectMapper()
    private val http =
        config().httpClient(httpClientConfig().setParam("http.connection.timeout", 5000).setParam("http.socket.timeout", 35000))

    @Test
    @DisplayName("읽기 한도를 넘기면 13023과 남은 초를 받고 안내한 시간 뒤 다시 호출할 수 있다")
    fun callTool_readLimitReached_returnsRetrySecondsAndAllowsRetry() {
        // Given
        val user = users.saveTestUser()
        val read = createToken(user)
        val draft = createToken(user, AgentTokenScope.DRAFT)
        call(draft).assertError(13021)
        repeat(59) { call(read).assertSuccess() }
        call(read, name = "list_rooms").assertSuccess()
        tools.seconds.addAndGet(48)

        // When
        val rejected = call(read)

        // Then
        assertThat(rejected.assertError(13023)).containsPattern("(?<![0-9])12\\s*초")
        for ((language, unit) in mapOf("en" to "second", "ja" to "秒", "zh" to "秒")) {
            assertThat(call(read, language = language).assertError(13023)).containsPattern("(?<![0-9])12\\s*$unit")
        }
        call(draft).assertError(13021)
        mcpRequest(read).initializeMcp().then().statusCode(200).body("result.serverInfo.name", equalTo("buzzet"))
        mcpRequest(read).postMcp("tools/list").then().statusCode(200).body("result.tools.name", hasItem(probe.name))
        tools.seconds.addAndGet(12)
        call(read).assertSuccess()
    }

    @Test
    @DisplayName("네 도구가 실행 중이면 다른 계정의 호출도 바로 거절하고 화면 요청과 자리 반환 뒤의 호출은 허용한다")
    fun callTool_fourRunning_rejectsFifthWhileScreenApiResponds() {
        // Given
        val token = createToken(users.saveTestUser())
        val other = users.saveTestUser()
        val otherToken = createToken(other)
        val pool = Executors.newFixedThreadPool(5)
        try {
            val running = List(4) { pool.submit<Response> { call(token, mode = "hold") } }
            assertThat(probe.started.await(10, SECONDS)).isTrue()

            // When
            val fifth = pool.submit<Response> { call(otherToken, name = "list_rooms") }.get(5, SECONDS)
            val screen = pool.submit<Response> { jwt.requestAs(other).config(http).get("/api/agent-tokens") }.get(5, SECONDS)

            // Then
            screen.then().statusCode(200).body("data[0].account.id", equalTo(other.id.toString()))
            assertThat(fifth.assertError(13023)).containsPattern("(?<![0-9])1\\s*초")
            probe.release.countDown()
            running.forEach { it.get(10, SECONDS).assertSuccess() }
            call(otherToken, name = "list_rooms").assertSuccess()
        } finally {
            probe.release.countDown()
            pool.shutdownNow()
            check(pool.awaitTermination(45, SECONDS))
        }
    }

    @Test
    @DisplayName("도구가 네 번 연속 예외로 끝나도 다음 도구를 실행할 수 있다")
    fun callTool_repeatedExceptions_releasesEverySlot() {
        // Given
        val token = createToken(users.saveTestUser())

        // When
        val failures = List(4) { call(token, mode = "fail") }
        val next = call(token)

        // Then
        failures.forEach { it.assertError(500) }
        next.assertSuccess()
    }

    private fun createToken(
        user: User,
        scope: AgentTokenScope = AgentTokenScope.READ,
    ): String {
        val body = mapOf("accountUserId" to user.id, "name" to "도구", "scopes" to listOf(scope.name), "expiryDays" to 90)
        return jwt.requestAs(user).contentType("application/json").body(body).post("/api/agent-tokens")
            .then().statusCode(201).extract().path("data.token")
    }

    private fun call(
        token: String,
        name: String = probe.name,
        mode: String? = null,
        language: String = "ko",
    ): Response {
        val arguments = if (mode == null) emptyMap() else mapOf("mode" to mode)
        return mcpRequest(token).config(http).header("Accept-Language", language)
            .postMcp("tools/call", mapOf("name" to name, "arguments" to arguments))
    }

    private fun Response.assertSuccess() {
        then().statusCode(200).body("result.isError", equalTo(false))
    }

    private fun Response.assertError(status: Int): String {
        val text = then().statusCode(200).body("result.isError", equalTo(true)).extract().path<String>("result.content[0].text")
        val error = mapper.readTree(text)
        assertThat(error.required("status").intValue()).isEqualTo(status)
        return error.required("message").textValue()
    }

    @TestConfiguration(proxyBeanMethods = false)
    class TestTools {
        val seconds = AtomicLong(17)

        @Bean
        @Primary
        fun testRequestLimiter() = AgentRequestLimiter { SECONDS.toNanos(seconds.get()) }

        @Bean fun limitProbe() = LimitProbe()
    }

    class LimitProbe : AgentTool {
        val started = CountDownLatch(4)
        val release = CountDownLatch(1)
        override val name = "test_limit"
        override val description = "호출 한도 시험용 도구"
        override val requiredScope = AgentTokenScope.READ
        override val inputSchema =
            mapOf("type" to "object", "properties" to mapOf("mode" to mapOf("type" to "string")))

        override fun execute(
            token: AuthenticatedAgentToken,
            arguments: Map<String, Any?>,
        ): Any {
            when (arguments["mode"]) {
                "hold" -> {
                    started.countDown()
                    check(release.await(30, SECONDS))
                }
                "fail" -> error("도구 실행 실패")
            }
            return emptyMap<String, Any>()
        }
    }
}
