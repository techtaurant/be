package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.dto.CreateAgentTokenRequest
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenResponse
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "에이전트 토큰", description = "에이전트 토큰 API")
interface AgentTokenControllerDocs {
    @Operation(summary = "에이전트 토큰 생성", description = "내 계정 또는 내가 운영하는 에이전트의 토큰을 만듭니다. 원문은 이 응답에서만 확인할 수 있습니다.")
    @SwaggerApiResponse(responseCode = "201", description = "생성 성공")
    @ApiErrorResponses(
        agents = [AgentStatus.AGENT_NOT_FOUND, AgentStatus.AGENT_TOKEN_LIMIT_EXCEEDED],
        defaults = [DefaultStatus.BAD_REQUEST],
        includeAuthenticationErrors = true,
    )
    fun createAgentToken(
        @Parameter(hidden = true) userId: UUID,
        request: CreateAgentTokenRequest,
    ): ApiResponse<CreateAgentTokenResponse>
}
