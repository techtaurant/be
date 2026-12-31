package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.infrastructure.out.AgentTokenRepository
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class AgentTokenAuthenticationService(
    private val repository: AgentTokenRepository,
) {
    @Transactional
    fun authenticate(tokenHash: String): AuthenticatedAgentToken? {
        val token = repository.findUnrevokedByHash(tokenHash) ?: return null
        val now = Instant.now()
        if (!token.expiresAt.isAfter(now)) return null

        val id = requireNotNull(token.id)
        val cutoff = now.minus(5, ChronoUnit.MINUTES)
        if (token.lastUsedAt == null || token.lastUsedAt.isBefore(cutoff)) {
            repository.updateLastUsedAtIfOlder(id, now, cutoff)
        }
        val allowedRoomIds =
            if (token.isRoomRestricted) {
                repository.findRoomsByTokenIds(listOf(id))[id].orEmpty().mapTo(mutableSetOf()) { it.id }
            } else {
                null
            }
        return AuthenticatedAgentToken(id, token.accountUserId, token.scopes, allowedRoomIds)
    }
}
