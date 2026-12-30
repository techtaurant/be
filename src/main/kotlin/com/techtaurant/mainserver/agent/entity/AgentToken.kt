package com.techtaurant.mainserver.agent.entity

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.common.base.EntityBase
import java.time.Instant
import java.util.UUID

class AgentToken(
    val accountUserId: UUID,
    val name: String,
    val tokenPrefix: String,
    val tokenHash: String,
    val scopes: Set<AgentTokenScope>,
    val expiresAt: Instant,
    val lastUsedAt: Instant? = null,
) : EntityBase()
