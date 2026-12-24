package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.util.UUID

@Schema(description = "시리즈 글 추가 요청")
data class AddSeriesPostsRequest(
    @field:NotEmpty(message = "추가할 글을 하나 이상 선택해야 합니다")
    @field:Size(max = 100, message = "한 번에 최대 100개까지 추가할 수 있습니다")
    @field:Schema(
        description = "시리즈 맨 뒤에 보낸 순서대로 추가할 글 ID 목록. 1~100개이며 같은 ID와 이미 담긴 글은 한 번만 처리하거나 건너뜁니다",
        example = "[\"01234567-89ab-cdef-0123-456789abcdef\"]",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postIds: List<UUID>,
)
