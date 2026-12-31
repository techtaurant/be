package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import java.util.UUID

class AuthenticatedAgentToken(
    val tokenId: UUID,
    val accountUserId: UUID,
    val scopes: Set<AgentTokenScope>,
    val allowedRoomIds: Set<UUID>?,
)
