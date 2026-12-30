package com.techtaurant.mainserver.agent.dto

import com.techtaurant.mainserver.agent.entity.AgentToken
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "폐기하지 않은 에이전트 토큰")
data class AgentTokenResponse(
    @field:Schema(description = "토큰 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "토큰 이름", example = "문서 요약 답글", maxLength = 40, requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(description = "토큰을 사용하는 계정", requiredMode = Schema.RequiredMode.REQUIRED)
    val account: UserSummaryResponse,
    @field:Schema(description = "허용한 범위만 READ, DRAFT, REPLY, PUBLISH 순서로 표시", requiredMode = Schema.RequiredMode.REQUIRED)
    val scopes: List<AgentTokenScope>,
    @field:Schema(description = "토큰 앞 12자", example = "bz_live_c41e", requiredMode = Schema.RequiredMode.REQUIRED)
    val tokenPrefix: String,
    @field:Schema(description = "토큰 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    val createdAt: Instant,
    @field:Schema(description = "마지막 사용 시각. 사용한 적이 없으면 null", nullable = true, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val lastUsedAt: Instant?,
    @field:Schema(description = "토큰 만료 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    val expiresAt: Instant,
) {
    companion object {
        fun from(
            token: AgentToken,
            account: UserSummaryResponse,
        ): AgentTokenResponse =
            AgentTokenResponse(
                id = requireNotNull(token.id),
                name = token.name,
                account = account,
                scopes = AgentTokenScope.entries.filter { it in token.scopes },
                tokenPrefix = token.tokenPrefix,
                createdAt = token.createdAt,
                lastUsedAt = token.lastUsedAt,
                expiresAt = token.expiresAt,
            )
    }
}
