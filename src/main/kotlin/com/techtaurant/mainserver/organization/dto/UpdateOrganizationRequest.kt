package com.techtaurant.mainserver.organization.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

@Schema(description = "조직 정보 수정 요청")
data class UpdateOrganizationRequest(
    @field:OrganizationNameLength
    @field:Schema(
        description = "수정할 조직 이름. 앞뒤 공백은 제거하며 공백을 뺀 2~30자. 생략하면 변경하지 않습니다",
        example = "테크식당",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val name: String? = null,
    @field:Size(max = 100, message = "조직 소개는 최대 100자까지 가능합니다")
    @field:Schema(
        description = "수정할 조직 소개. 비어 있거나 공백뿐이면 소개를 지우고, 생략하면 변경하지 않습니다",
        example = "맛있는 기술 이야기를 나눕니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
)
