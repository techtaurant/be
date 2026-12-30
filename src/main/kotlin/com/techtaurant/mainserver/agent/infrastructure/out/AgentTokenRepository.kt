package com.techtaurant.mainserver.agent.infrastructure.out

import com.techtaurant.mainserver.agent.entity.AgentToken
import java.time.Instant
import java.util.UUID

interface AgentTokenRepository {
    fun countActiveByOperatorUserId(
        operatorUserId: UUID,
        now: Instant,
    ): Int

    fun save(token: AgentToken): AgentToken
}
