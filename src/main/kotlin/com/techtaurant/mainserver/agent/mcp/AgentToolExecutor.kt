package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.agent.application.AgentTokenPermissionPolicy
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.common.status.StatusMessageResolver
import io.modelcontextprotocol.spec.McpSchema.CallToolResult
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionOperations
import java.util.concurrent.TimeUnit

@Component
class AgentToolExecutor(
    private val transactions: TransactionOperations,
    private val objectMapper: ObjectMapper,
    private val messages: StatusMessageResolver,
    private val request: HttpServletRequest,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private fun currentToken(): AuthenticatedAgentToken? =
        SecurityContextHolder.getContext().authentication?.principal as? AuthenticatedAgentToken

    fun isVisible(tool: AgentTool): Boolean {
        val token = currentToken() ?: return false
        return AgentTokenPermissionPolicy.hasScope(token, tool.requiredScope)
    }

    fun execute(
        tool: AgentTool,
        arguments: Map<String, Any?>,
    ): CallToolResult {
        val started = System.nanoTime()
        val token = currentToken()
        val (status, text) =
            try {
                if (token == null) throw ApiException(AgentStatus.AGENT_TOKEN_INVALID)
                AgentTokenPermissionPolicy.requireScope(token, tool.requiredScope)
                val result = transactions.execute { objectMapper.writeValueAsString(tool.execute(token, arguments)) }
                200 to checkNotNull(result)
            } catch (e: ApiException) {
                errorResult(e.status)
            } catch (_: Exception) {
                errorResult(DefaultStatus.SERVER_ERROR)
            }

        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        log.info("tokenId={} tool={} status={} elapsedMs={}", token?.tokenId, tool.name, status, elapsedMs)
        return CallToolResult.builder().addTextContent(text).isError(status != 200).build()
    }

    private fun errorResult(status: StatusIfs): Pair<Int, String> =
        try {
            val code = status.getCustomStatusCode()
            val message = messages.resolve(status, request)
            code to objectMapper.writeValueAsString(mapOf("status" to code, "message" to message))
        } catch (_: Exception) {
            500 to """{"status":500,"message":"Server Error"}"""
        }
}
