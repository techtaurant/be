package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.application.AgentAccountService
import com.techtaurant.mainserver.agent.dto.AgentResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentRequest
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/agents")
class AgentController(
    private val agentAccountService: AgentAccountService,
) : AgentControllerDocs {
    @GetMapping
    override fun getMyAgents(
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<List<AgentResponse>> = ApiResponse.ok(agentAccountService.getMyAgents(userId))

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createAgent(
        @AuthenticationPrincipal userId: UUID,
        @RequestBody request: CreateAgentRequest,
    ): ApiResponse<AgentResponse> = ApiResponse.created(agentAccountService.createAgent(userId, request))
}
