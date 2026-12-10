package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.Organization
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "조직 생성 응답")
data class CreateOrganizationResponse(
    @field:Schema(
        description = "생성한 조직 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val id: UUID,
) {
    companion object {
        fun from(organization: Organization): CreateOrganizationResponse =
            CreateOrganizationResponse(
                id = organization.id!!,
            )
    }
}
