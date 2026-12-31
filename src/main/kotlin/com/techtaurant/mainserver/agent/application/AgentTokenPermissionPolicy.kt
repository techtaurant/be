package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import com.techtaurant.mainserver.common.exception.ApiException
import java.util.UUID

internal object AgentTokenPermissionPolicy {
    fun hasScope(
        token: AuthenticatedAgentToken,
        scope: AgentTokenScope,
    ): Boolean = scope in token.scopes

    fun requireScope(
        token: AuthenticatedAgentToken,
        scope: AgentTokenScope,
    ) {
        if (!hasScope(token, scope)) throw ApiException(AgentStatus.AGENT_TOKEN_SCOPE_REQUIRED)
    }

    fun isRoomAllowed(
        token: AuthenticatedAgentToken,
        roomId: UUID,
    ): Boolean = token.allowedRoomIds?.contains(roomId) ?: true

    fun requireAllRoomsAllowed(
        token: AuthenticatedAgentToken,
        roomIds: Collection<UUID>,
    ) {
        val allowed = token.allowedRoomIds ?: return
        if (allowed.isEmpty() || !allowed.containsAll(roomIds)) throw ApiException(AgentStatus.AGENT_TOKEN_ROOM_NOT_ALLOWED)
    }

    fun requireAnyRoomAllowed(
        token: AuthenticatedAgentToken,
        roomIds: Collection<UUID>,
    ) {
        val allowed = token.allowedRoomIds ?: return
        if (roomIds.none { it in allowed }) throw ApiException(AgentStatus.AGENT_TOKEN_ROOM_NOT_ALLOWED)
    }
}
