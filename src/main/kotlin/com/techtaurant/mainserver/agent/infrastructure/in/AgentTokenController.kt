package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.application.AgentTokenService
import com.techtaurant.mainserver.agent.dto.AgentTokenResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenRequest
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenResponse
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/agent-tokens")
class AgentTokenController(
    private val agentTokenService: AgentTokenService,
) : AgentTokenControllerDocs {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createAgentToken(
        @AuthenticationPrincipal userId: UUID,
        @RequestBody request: CreateAgentTokenRequest,
    ): ApiResponse<CreateAgentTokenResponse> = ApiResponse.created(agentTokenService.createAgentToken(userId, request))

    @GetMapping
    override fun getAgentTokens(
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<List<AgentTokenResponse>> = ApiResponse.ok(agentTokenService.getAgentTokens(userId))

    @DeleteMapping("/{tokenId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun revokeAgentToken(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable tokenId: UUID,
    ) {
        agentTokenService.revokeAgentToken(userId, tokenId)
    }
}
