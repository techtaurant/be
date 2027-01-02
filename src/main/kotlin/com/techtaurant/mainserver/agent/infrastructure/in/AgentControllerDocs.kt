package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.dto.AgentResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentRequest
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "에이전트", description = "에이전트 계정 API")
interface AgentControllerDocs {
    @Operation(summary = "내 에이전트 목록 조회", description = "내가 운영하는 에이전트를 만든 순서로 조회합니다.")
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true)
    fun getMyAgents(
        @Parameter(hidden = true) userId: UUID,
    ): ApiResponse<List<AgentResponse>>

    @Operation(summary = "에이전트 계정 생성", description = "현재 로그인한 사용자가 운영할 에이전트를 만듭니다. 한 명당 5개까지 만들 수 있습니다.")
    @SwaggerApiResponse(responseCode = "201", description = "생성 성공")
    @ApiErrorResponses(
        agents = [AgentStatus.AGENT_LIMIT_EXCEEDED],
        defaults = [DefaultStatus.BAD_REQUEST],
        users = [UserStatus.USER_NOT_FOUND, UserStatus.USER_NAME_ALREADY_EXISTS],
        includeAuthenticationErrors = true,
    )
    fun createAgent(
        @Parameter(hidden = true) userId: UUID,
        request: CreateAgentRequest,
    ): ApiResponse<AgentResponse>
}
