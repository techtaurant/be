package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.organization.entity.Organization
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "게시물이 발행된 조직 정보")
data class PostOrganizationResponse(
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
) {
    companion object {
        fun from(
            organization: Organization,
            logoUrl: String?,
        ): PostOrganizationResponse =
            PostOrganizationResponse(
                id = organization.id!!,
                name = organization.name,
                logoUrl = logoUrl,
            )
    }
}
