package com.techtaurant.mainserver.organization.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

@Schema(description = "조직 생성 요청")
data class CreateOrganizationRequest(
    @field:OrganizationNameLength
    @field:Schema(
        description = "조직 이름. 앞뒤 공백은 제거하며 공백을 뺀 2~30자",
        example = "테크식당",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val name: String,
    @field:Size(max = 100, message = "조직 소개는 최대 100자까지 가능합니다")
    @field:Schema(
        description = "조직 소개. 최대 100자이며 비어 있거나 공백뿐이면 저장하지 않습니다",
        example = "맛있는 기술 이야기를 나눕니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
    @field:Schema(
        description = "비멤버의 가입 요청을 받을지 여부. 생략하면 받습니다",
        example = "true",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        defaultValue = "true",
    )
    val isAcceptingJoinRequests: Boolean = true,
)
