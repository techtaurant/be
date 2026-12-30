package com.techtaurant.mainserver.agent.infrastructure.out

import com.techtaurant.mainserver.agent.entity.AgentToken

interface AgentTokenRepository {
    fun save(token: AgentToken): AgentToken
}
