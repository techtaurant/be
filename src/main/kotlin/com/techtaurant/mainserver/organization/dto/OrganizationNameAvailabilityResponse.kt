package com.techtaurant.mainserver.organization.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "조직 이름 사용 가능 여부")
data class OrganizationNameAvailabilityResponse(
    @field:Schema(
        description = "다른 조직이 같은 이름(앞뒤 공백을 빼고 대소문자를 무시해 비교)을 쓰고 있지 않으면 true",
        example = "true",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val isAvailable: Boolean,
)
