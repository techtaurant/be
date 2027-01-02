package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.dto.AgentTokenResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenRequest
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenResponse
import com.techtaurant.mainserver.agent.entity.AgentToken
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.agent.infrastructure.out.AgentTokenRepository
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.HexFormat
import java.util.UUID

private const val MAX_ACTIVE_TOKEN_COUNT = 20
private val ALLOWED_EXPIRY_DAYS = setOf(30, 90, 365)

@Service
class AgentTokenService(
    private val userRepository: UserRepository,
    private val userSummaryReadService: UserSummaryReadService,
    private val agentTokenRepository: AgentTokenRepository,
    private val roomRepository: RoomRepository,
    private val jwtTokenProvider: JwtTokenProvider,
) {
    private val secureRandom = SecureRandom()

    @Transactional
    fun createAgentToken(
        userId: UUID,
        request: CreateAgentTokenRequest,
    ): CreateAgentTokenResponse {
        val name = request.name.trim()
        if (name.codePointCount(0, name.length) !in 1..40 || request.scopes.isEmpty() || request.expiryDays !in ALLOWED_EXPIRY_DAYS) {
            throw ApiException(DefaultStatus.BAD_REQUEST)
        }
        if (request.roomIds.size > AgentToken.MAX_ROOM_COUNT) throw ApiException(DefaultStatus.BAD_REQUEST)
        val account = userRepository.findById(request.accountUserId).orElseThrow { ApiException(AgentStatus.AGENT_NOT_FOUND) }
        if (account.id != userId && account.operatorUserId != userId) throw ApiException(AgentStatus.AGENT_NOT_FOUND)

        val roomIds = request.roomIds.distinct()
        if (roomIds.isNotEmpty() && roomRepository.countByIds(roomIds) != roomIds.size) {
            throw ApiException(RoomStatus.ROOM_NOT_FOUND)
        }

        val now = Instant.now()
        if (agentTokenRepository.countActiveByOperatorUserId(userId, now) >= MAX_ACTIVE_TOKEN_COUNT) {
            throw ApiException(AgentStatus.AGENT_TOKEN_LIMIT_EXCEEDED)
        }

        val rawToken = "bz_live_" + HexFormat.of().formatHex(ByteArray(16).also(secureRandom::nextBytes))
        val token =
            AgentToken(
                accountUserId = request.accountUserId,
                name = name,
                tokenPrefix = rawToken.take(12),
                tokenHash = jwtTokenProvider.hashToken(rawToken),
                scopes = request.scopes.toSet(),
                expiresAt = now.plus(request.expiryDays.toLong(), ChronoUnit.DAYS),
                isRoomRestricted = roomIds.isNotEmpty(),
            )
        val tokenId = requireNotNull(agentTokenRepository.save(token).id)
        agentTokenRepository.saveRooms(tokenId, roomIds)
        return CreateAgentTokenResponse(tokenId, rawToken)
    }

    @Transactional(readOnly = true)
    fun getAgentTokens(userId: UUID): List<AgentTokenResponse> {
        val tokens = agentTokenRepository.findAllUnrevokedByOperatorUserId(userId)
        val accounts = userSummaryReadService.getUserSummaries(tokens.map { it.accountUserId })
        val roomsByTokenId = agentTokenRepository.findRoomsByTokenIds(tokens.map { requireNotNull(it.id) })
        return tokens.mapNotNull { token ->
            val account = accounts[token.accountUserId] ?: return@mapNotNull null
            AgentTokenResponse.from(token, account, roomsByTokenId[token.id].orEmpty())
        }
    }

    @Transactional
    fun revokeAgentToken(
        userId: UUID,
        tokenId: UUID,
    ) {
        if (!agentTokenRepository.revokeByIdAndOperatorUserId(tokenId, userId, Instant.now())) {
            throw ApiException(AgentStatus.AGENT_TOKEN_NOT_FOUND)
        }
    }
}
