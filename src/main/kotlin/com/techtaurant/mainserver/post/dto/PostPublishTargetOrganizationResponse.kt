package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "글을 발행할 수 있는 조직")
data class PostPublishTargetOrganizationResponse(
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
    @field:Schema(description = "이 조직에서 나의 역할", example = "MEMBER", requiredMode = Schema.RequiredMode.REQUIRED)
    val role: OrganizationRole,
) {
    companion object {
        fun from(
            organization: PostOrganizationResponse,
            role: OrganizationRole,
        ): PostPublishTargetOrganizationResponse =
            PostPublishTargetOrganizationResponse(
                id = organization.id,
                name = organization.name,
                logoUrl = organization.logoUrl,
                role = role,
            )
    }
}
