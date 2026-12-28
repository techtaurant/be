package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.series.entity.Series
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

@Schema(description = "시리즈 수정 요청")
data class UpdateSeriesRequest(
    @field:Pattern(regexp = ".*\\S.*", flags = [Pattern.Flag.DOTALL], message = "시리즈 이름은 비어 있을 수 없습니다")
    @field:Size(max = Series.MAX_TITLE_LENGTH, message = "시리즈 이름은 최대 40자까지 가능합니다")
    @field:Schema(
        description = "수정할 시리즈 이름. 최대 40자이며 앞뒤 공백은 제거합니다. 생략하면 변경하지 않습니다",
        example = "코틀린 입문",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val title: String? = null,
    @field:Schema(
        description = "수정할 시리즈 소개. 비어 있거나 공백뿐이면 소개를 지우고, 생략하면 변경하지 않습니다",
        example = "코틀린을 처음 배우는 사람을 위한 글 모음",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
)
