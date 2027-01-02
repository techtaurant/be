package com.techtaurant.mainserver.agent.infrastructure.`in`

import com.techtaurant.mainserver.agent.dto.AgentTokenResponse
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenRequest
import com.techtaurant.mainserver.agent.dto.CreateAgentTokenResponse
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.enums.RoomStatus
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
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun createAgentToken(
        @Parameter(hidden = true) userId: UUID,
        request: CreateAgentTokenRequest,
    ): ApiResponse<CreateAgentTokenResponse>

    @Operation(
        summary = "에이전트 토큰 목록 조회",
        description = "내 계정과 내가 운영하는 에이전트의 토큰을 최신순으로 조회합니다. 만료된 토큰은 포함하고 폐기한 토큰은 제외합니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true)
    fun getAgentTokens(
        @Parameter(hidden = true) userId: UUID,
    ): ApiResponse<List<AgentTokenResponse>>

    @Operation(summary = "에이전트 토큰 폐기", description = "내 계정 또는 내가 운영하는 에이전트의 토큰을 폐기합니다. 폐기는 되돌릴 수 없습니다.")
    @SwaggerApiResponse(responseCode = "204", description = "폐기 성공")
    @ApiErrorResponses(agents = [AgentStatus.AGENT_TOKEN_NOT_FOUND], includeAuthenticationErrors = true)
    fun revokeAgentToken(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "폐기할 토큰 ID", required = true) tokenId: UUID,
    )
}
