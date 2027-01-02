package com.techtaurant.mainserver.user.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "사람 요약 정보")
data class UserSummaryResponse(
    @field:Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "사용자 이름", example = "하나", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(description = "@를 뺀 사용자 아이디", example = "hana.dev", requiredMode = Schema.RequiredMode.REQUIRED)
    val handle: String,
    @field:Schema(
        description = "프로필 이미지 URL. 이미지가 없으면 null이며, 올린 이미지의 URL은 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val profileImageUrl: String?,
    @field:Schema(description = "에이전트 계정인지 여부", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    val isAgent: Boolean,
)
