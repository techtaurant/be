package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.util.UUID
import java.util.concurrent.TimeUnit.SECONDS

@DisplayName("에이전트 계정별 도구 호출 한도")
class AgentRequestLimiterTest {
    private var seconds = 17L
    private val limiter = AgentRequestLimiter { SECONDS.toNanos(seconds) }

    @Test
    @DisplayName("읽기 61번째부터 남은 초를 알려 주고 첫 호출에서 60초가 지나면 다시 허용한다")
    fun acquire_readLimitReached_resetsOneMinuteAfterFirstCall() {
        // Given
        val token = tokenFor(UUID.randomUUID())
        assertThat(call(token)).isNull()
        seconds += 48
        repeat(59) { assertThat(call(token)).isNull() }

        // When
        val rejected = call(token)
        seconds += 11
        val lastSecond = call(token)
        seconds++
        val nextWindow = call(token)

        // Then
        assertThat(rejected).isEqualTo(12)
        assertThat(lastSecond).isEqualTo(1)
        assertThat(nextWindow).isNull()
    }

    @Test
    @DisplayName("쓰기 범위를 합쳐 열 번까지 허용하고 쓰기 한도를 채워도 읽기는 허용한다")
    fun acquire_writeLimitReached_stillAllowsReads() {
        // Given
        val token = tokenFor(UUID.randomUUID())
        val writes = listOf(AgentTokenScope.DRAFT, AgentTokenScope.REPLY, AgentTokenScope.PUBLISH)
        repeat(10) { assertThat(call(token, writes[it % writes.size])).isNull() }

        // When
        val write = call(token, AgentTokenScope.DRAFT)
        val read = call(token)

        // Then
        assertThat(write).isEqualTo(60)
        assertThat(read).isNull()
    }

    @Test
    @DisplayName("같은 계정의 두 토큰은 읽기 한도를 공유하고 다른 계정은 따로 센다")
    fun acquire_alternatingTokens_countsOnlySameAccountTogether() {
        // Given
        val account = UUID.randomUUID()
        val tokens = listOf(tokenFor(account), tokenFor(account))
        repeat(60) { assertThat(call(tokens[it % 2])).isNull() }

        // When
        val sameAccount = call(tokens.first())
        val otherAccount = call(tokenFor(UUID.randomUUID()))

        // Then
        assertThat(sameAccount).isEqualTo(60)
        assertThat(otherAccount).isNull()
    }

    @Test
    @DisplayName("다른 계정들이 네 자리를 모두 써서 거절된 호출은 읽기와 쓰기 한도에서 차감하지 않는다")
    fun acquire_allSlotsBusy_preservesReadAndWriteQuotas() {
        // Given
        val token = tokenFor(UUID.randomUUID())
        repeat(4) {
            val other = tokenFor(UUID.randomUUID())
            assertThat(limiter.acquireOrRetryAfterSeconds(other, AgentTokenScope.READ)).isNull()
        }

        // When
        val read = call(token)
        val write = call(token, AgentTokenScope.DRAFT)
        repeat(4) { limiter.release() }
        seconds += 15

        // Then
        assertThat(read).isEqualTo(1)
        assertThat(write).isEqualTo(1)
        assertAll(
            {
                repeat(60) { assertThat(call(token)).describedAs("읽기 %d번째", it + 1).isNull() }
                assertThat(call(token)).isEqualTo(60)
            },
            {
                repeat(10) { assertThat(call(token, AgentTokenScope.DRAFT)).describedAs("쓰기 %d번째", it + 1).isNull() }
                assertThat(call(token, AgentTokenScope.DRAFT)).isEqualTo(60)
            },
        )
    }

    @Test
    @DisplayName("자리가 없어 거절되어도 이미 쓴 횟수와 첫 호출부터 세는 1분은 그대로 유지된다")
    fun acquire_allSlotsBusy_preservesExistingCountsAndWindowStart() {
        // Given
        val token = tokenFor(UUID.randomUUID())
        assertThat(call(token)).isNull()
        assertThat(call(token, AgentTokenScope.DRAFT)).isNull()
        seconds += 15
        repeat(4) {
            val other = tokenFor(UUID.randomUUID())
            assertThat(limiter.acquireOrRetryAfterSeconds(other, AgentTokenScope.READ)).isNull()
        }

        // When
        val read = call(token)
        val write = call(token, AgentTokenScope.DRAFT)
        repeat(4) { limiter.release() }

        // Then
        assertThat(read).isEqualTo(1)
        assertThat(write).isEqualTo(1)
        assertAll(
            {
                repeat(59) { assertThat(call(token)).describedAs("읽기 %d번째", it + 2).isNull() }
                assertThat(call(token)).describedAs("읽기 61번째").isEqualTo(45)
            },
            {
                repeat(9) { assertThat(call(token, AgentTokenScope.DRAFT)).describedAs("쓰기 %d번째", it + 2).isNull() }
                assertThat(call(token, AgentTokenScope.DRAFT)).describedAs("쓰기 11번째").isEqualTo(45)
            },
        )
        seconds += 45
        assertThat(call(token)).isNull()
        assertThat(call(token, AgentTokenScope.DRAFT)).isNull()
    }

    private fun tokenFor(account: UUID) = AuthenticatedAgentToken(UUID.randomUUID(), account, AgentTokenScope.entries.toSet(), null)

    private fun call(
        token: AuthenticatedAgentToken,
        scope: AgentTokenScope = AgentTokenScope.READ,
    ): Int? {
        val retryAfter = limiter.acquireOrRetryAfterSeconds(token, scope)
        if (retryAfter == null) limiter.release()
        return retryAfter
    }
}
