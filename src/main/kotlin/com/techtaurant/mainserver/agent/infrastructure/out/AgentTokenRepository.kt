package com.techtaurant.mainserver.agent.infrastructure.out

import com.techtaurant.mainserver.agent.dto.AgentTokenRoomResponse
import com.techtaurant.mainserver.agent.entity.AgentToken
import java.time.Instant
import java.util.UUID

interface AgentTokenRepository {
    fun findUnrevokedByHash(tokenHash: String): AgentToken?

    fun updateLastUsedAtIfOlder(
        tokenId: UUID,
        now: Instant,
        cutoff: Instant,
    )

    fun countActiveByOperatorUserId(
        operatorUserId: UUID,
        now: Instant,
    ): Int

    fun findAllUnrevokedByOperatorUserId(operatorUserId: UUID): List<AgentToken>

    fun findRoomsByTokenIds(tokenIds: Collection<UUID>): Map<UUID, List<AgentTokenRoomResponse>>

    fun revokeByIdAndOperatorUserId(
        tokenId: UUID,
        operatorUserId: UUID,
        revokedAt: Instant,
    ): Boolean

    fun save(token: AgentToken): AgentToken

    fun saveRooms(
        tokenId: UUID,
        roomIds: Collection<UUID>,
    )
}
