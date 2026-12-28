package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "사용자가 속한 조직")
data class UserOrganizationResponse(
    @field:Schema(description = "조직 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "조직 이름", example = "테크식당", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "조직 로고 다운로드 URL. 로고가 없으면 null이며, URL은 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/organizations/logo.png",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val logoUrl: String?,
    @field:Schema(description = "이 조직에서 그 사용자의 역할", example = "ADMIN", requiredMode = Schema.RequiredMode.REQUIRED)
    val role: OrganizationRole,
) {
    companion object {
        fun from(
            organization: PostOrganizationResponse,
            role: OrganizationRole,
        ): UserOrganizationResponse =
            UserOrganizationResponse(
                id = organization.id,
                name = organization.name,
                logoUrl = organization.logoUrl,
                role = role,
            )
    }
}
