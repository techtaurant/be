package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "조직 멤버 응답")
data class OrganizationMemberResponse(
    @field:Schema(description = "멤버의 사용자 요약", requiredMode = Schema.RequiredMode.REQUIRED)
    val user: UserSummaryResponse,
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
            user: UserSummaryResponse,
        ): OrganizationMemberResponse =
            OrganizationMemberResponse(
                user = user,
                role = member.role,
                joinedAt = member.createdAt,
                postCount = 0,
            )
    }
}
