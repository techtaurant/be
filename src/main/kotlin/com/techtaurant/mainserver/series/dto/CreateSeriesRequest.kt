package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.series.entity.Series
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

@Schema(description = "시리즈 생성 요청")
data class CreateSeriesRequest(
    @field:Schema(
        description = "조직 시리즈로 만들 조직 ID. 그 조직 멤버만 만들 수 있고, 생략하면 본인의 개인 시리즈가 됩니다",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val organizationId: UUID? = null,
    @field:NotBlank(message = "시리즈 이름은 비어 있을 수 없습니다")
    @field:Size(max = Series.MAX_TITLE_LENGTH, message = "시리즈 이름은 최대 40자까지 가능합니다")
    @field:Schema(
        description = "시리즈 이름. 최대 40자이며 앞뒤 공백은 제거합니다",
        example = "코틀린 입문",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val title: String,
    @field:Schema(
        description = "시리즈 소개. 비어 있거나 공백뿐이면 저장하지 않습니다",
        example = "코틀린을 처음 배우는 사람을 위한 글 모음",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
)
