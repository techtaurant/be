package com.techtaurant.mainserver.room.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

@Schema(description = "방 이름 표기와 소개 수정 요청")
data class UpdateRoomRequest(
    @field:Schema(
        description = "앞뒤 공백과 앞의 #을 뗀 뒤 기존 이름의 대소문자만 바꿀 수 있습니다. 생략하면 이름을 유지합니다",
        example = "PostgreSQL",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val name: String? = null,
    @field:Size(max = 100, message = "방 소개는 최대 100자까지 가능합니다")
    @field:Schema(
        description = "방 소개는 최대 100자입니다. 빈 문자열이나 공백만 보내면 소개를 지우고, 생략하면 유지합니다",
        example = "PostgreSQL을 쓰며 배운 것을 나눕니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
)
