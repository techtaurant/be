package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.dto.AgentResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentRequest
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.application.isUserNameUniqueConstraintViolation
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

private const val MAX_AGENT_COUNT = 5

@Service
class AgentAccountService(
    private val userRepository: UserRepository,
) {
    @Transactional(readOnly = true)
    fun getMyAgents(operatorUserId: UUID): List<AgentResponse> =
        userRepository.findAllByOperatorUserIdOrderByCreatedAtAsc(operatorUserId).map(AgentResponse::from)

    @Transactional
    fun createAgent(
        operatorUserId: UUID,
        request: CreateAgentRequest,
    ): AgentResponse {
        val name = request.name.trim()
        if (name.codePointCount(0, name.length) !in 1..User.MAX_NAME_LENGTH) throw ApiException(DefaultStatus.BAD_REQUEST)
        if (!userRepository.existsById(operatorUserId)) throw ApiException(UserStatus.USER_NOT_FOUND)
        val agentCount = userRepository.findAllByOperatorUserIdOrderByCreatedAtAsc(operatorUserId).size
        if (agentCount >= MAX_AGENT_COUNT) throw ApiException(AgentStatus.AGENT_LIMIT_EXCEEDED)

        val identifier = UUID.randomUUID()
        val agent =
            User(
                name = name,
                email = "agent-$identifier@agent.invalid",
                provider = OAuthProvider.SYSTEM,
                identifier = "agent:$identifier",
                role = UserRole.AGENT,
                profileImageUrl = "",
                operatorUserId = operatorUserId,
            )
        try {
            return AgentResponse.from(userRepository.save(agent))
        } catch (exception: DataIntegrityViolationException) {
            if (isUserNameUniqueConstraintViolation(exception)) throw ApiException(UserStatus.USER_NAME_ALREADY_EXISTS)
            throw exception
        }
    }
}
