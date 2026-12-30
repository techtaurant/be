package com.techtaurant.mainserver.agent.infrastructure.out

import com.techtaurant.mainserver.agent.entity.AgentToken
import java.time.Instant
import java.util.UUID

interface AgentTokenRepository {
    fun countActiveByOperatorUserId(
        operatorUserId: UUID,
        now: Instant,
    ): Int

    fun findAllUnrevokedByOperatorUserId(operatorUserId: UUID): List<AgentToken>

    fun revokeByIdAndOperatorUserId(
        tokenId: UUID,
        operatorUserId: UUID,
        revokedAt: Instant,
    ): Boolean

    fun save(token: AgentToken): AgentToken
}
