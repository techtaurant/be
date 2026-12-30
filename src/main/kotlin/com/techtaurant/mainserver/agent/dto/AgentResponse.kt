package com.techtaurant.mainserver.agent.dto

import com.techtaurant.mainserver.user.entity.User
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "내가 운영하는 에이전트 계정")
data class AgentResponse(
    @field:Schema(description = "에이전트 사용자 ID")
    val id: UUID,
    @field:Schema(description = "에이전트 이름", example = "doc-agent")
    val name: String,
    @field:Schema(description = "계정 생성 시각")
    val createdAt: Instant,
) {
    companion object {
        fun from(user: User): AgentResponse = AgentResponse(requireNotNull(user.id), user.name, user.createdAt)
    }
}
