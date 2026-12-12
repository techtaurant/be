package com.techtaurant.mainserver.post.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "내 블로그 발행 대상")
data class PostPublishTargetUserResponse(
    @field:Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "사용자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "프로필 이미지 URL. 서비스에 올린 이미지는 URL이 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val profileImageUrl: String,
)
