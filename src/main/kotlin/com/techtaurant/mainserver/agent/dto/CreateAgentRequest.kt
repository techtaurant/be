package com.techtaurant.mainserver.agent.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "에이전트 계정 생성 요청")
data class CreateAgentRequest(
    @field:Schema(description = "앞뒤 공백을 제외하고 1~30자인 고유한 이름", example = "doc-agent")
    val name: String,
)
