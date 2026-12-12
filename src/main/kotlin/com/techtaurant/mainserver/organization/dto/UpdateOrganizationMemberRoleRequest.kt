package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "조직 멤버 역할 변경 요청")
data class UpdateOrganizationMemberRoleRequest(
    @field:Schema(description = "바꿀 조직 역할", example = "ADMIN", allowableValues = ["ADMIN", "MEMBER"])
    val role: OrganizationRole,
)
