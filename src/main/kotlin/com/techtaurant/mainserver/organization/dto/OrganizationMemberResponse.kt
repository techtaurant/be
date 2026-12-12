package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "조직 멤버 응답")
data class OrganizationMemberResponse(
    @field:Schema(
        description = "멤버의 사용자 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val userId: UUID,
    @field:Schema(description = "멤버의 사용자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "멤버의 프로필 이미지 URL. 서비스에 올린 이미지는 URL이 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val profileImageUrl: String,
    @field:Schema(description = "조직 안의 역할", example = "ADMIN", requiredMode = Schema.RequiredMode.REQUIRED)
    val role: OrganizationRole,
    @field:Schema(description = "조직에 가입한 시각", example = "2026-12-10T09:30:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val joinedAt: Instant,
    @field:Schema(
        description = "멤버가 이 조직에 쓴 글 수. 글과 조직이 연결되기 전까지는 항상 0",
        example = "0",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postCount: Long,
) {
    companion object {
        fun from(
            member: OrganizationMember,
            profile: UserProfileImageResponse,
        ): OrganizationMemberResponse =
            OrganizationMemberResponse(
                userId = member.user.id!!,
                name = profile.authorName,
                profileImageUrl = profile.profileImageUrl,
                role = member.role,
                joinedAt = member.createdAt,
                postCount = 0,
            )
    }
}
