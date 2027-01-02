package com.techtaurant.mainserver.agent.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "에이전트 토큰 생성 응답")
class CreateAgentTokenResponse(
    @field:Schema(description = "토큰 ID", example = "01234567-89ab-cdef-0123-456789abcdef")
    val id: UUID,
    @field:Schema(description = "생성할 때만 확인할 수 있는 토큰 원문", pattern = "^bz_live_[0-9a-f]{32}$")
    val token: String,
) {
    override fun toString(): String = "CreateAgentTokenResponse(id=$id)"
}
