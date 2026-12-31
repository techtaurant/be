package com.techtaurant.mainserver.agent.dto

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import com.techtaurant.mainserver.agent.entity.AgentToken
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "에이전트 토큰 생성 요청")
data class CreateAgentTokenRequest(
    @field:Schema(description = "앞뒤 공백을 제외하고 1~40자인 토큰 이름", example = "내 노트북의 코딩 도구")
    val name: String,
    @field:Schema(description = "내 계정 또는 내가 운영하는 에이전트의 사용자 ID", example = "01234567-89ab-cdef-0123-456789abcdef")
    val accountUserId: UUID,
    @field:Schema(description = "하나 이상의 권한 범위. 중복은 한 번만 적용합니다.", example = """["READ", "DRAFT"]""")
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    val scopes: List<AgentTokenScope>,
    @field:Schema(description = "생성일부터 만료까지의 일수", allowableValues = ["30", "90", "365"], example = "90")
    val expiryDays: Int,
    @field:ArraySchema(
        maxItems = AgentToken.MAX_ROOM_COUNT,
        schema = Schema(description = "방 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema =
            Schema(
                description = "글과 메시지를 쓸 방 ID 목록. 생략하거나 비우면 모든 방에 쓸 수 있고, 같은 방은 한 번만 저장합니다.",
            ),
    )
    @get:Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    val roomIds: List<UUID> = emptyList(),
)
