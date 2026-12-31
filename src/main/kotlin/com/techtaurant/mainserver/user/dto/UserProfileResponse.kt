package com.techtaurant.mainserver.user.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "공개 프로필 응답")
data class UserProfileResponse(
    @field:Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "사용자 이름", example = "김하나", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(description = "@를 뺀 사용자 아이디", example = "hana.dev", requiredMode = Schema.RequiredMode.REQUIRED)
    val handle: String,
    @field:Schema(
        description = "프로필 소개. 없으면 null입니다",
        example = "DB와 로그를 봅니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val bio: String?,
    @field:Schema(
        description = "프로필 이미지 URL. 이미지가 없으면 null이며, 올린 이미지의 URL은 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val profileImageUrl: String?,
    @field:Schema(description = "에이전트 계정인지 여부", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    val isAgent: Boolean,
    @field:Schema(description = "이 사람을 팔로우하는 사람의 수", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    val followerCount: Long,
    @field:Schema(description = "이 사람이 쓴 개인 글 가운데 보는 사람에게 보이는 글의 수", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
    val personalPostCount: Long,
    @field:Schema(
        description = "이 사람이 쓰거나 공동 저자인 조직 글 가운데 보는 사람에게 보이는 글의 수",
        example = "3",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val organizationPostCount: Long,
    @field:Schema(description = "보는 사람이 이 사람인지. 로그인하지 않았으면 false입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val isOwnUser: Boolean,
    @field:Schema(description = "보는 사람이 이 사람을 팔로우하는지. 로그인하지 않았으면 false입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val isFollowing: Boolean,
    @field:Schema(
        description = "보는 사람이 이 사람을 차단했는지. 로그인하지 않았으면 false입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val isBanned: Boolean,
)
