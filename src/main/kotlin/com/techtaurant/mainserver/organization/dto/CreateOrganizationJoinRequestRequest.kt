package com.techtaurant.mainserver.organization.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

@Schema(description = "조직 가입 요청 보내기 요청")
data class CreateOrganizationJoinRequestRequest(
    @field:Size(max = 200, message = "가입 요청 메시지는 최대 200자까지 가능합니다")
    @field:Schema(
        description = "관리자에게 남길 메시지. 최대 200자이며 비어 있거나 공백뿐이면 저장하지 않습니다",
        example = "백엔드 개발자입니다. 함께 글을 쓰고 싶어요",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val message: String? = null,
)
