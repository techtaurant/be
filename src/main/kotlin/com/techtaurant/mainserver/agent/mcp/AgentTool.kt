package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.enums.AgentTokenScope

interface AgentTool {
    val name: String
    val description: String
    val requiredScope: AgentTokenScope
    val inputSchema: Map<String, Any>

    fun execute(
        token: AuthenticatedAgentToken,
        arguments: Map<String, Any?>,
    ): Any
}
