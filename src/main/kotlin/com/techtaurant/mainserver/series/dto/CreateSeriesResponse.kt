package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.series.entity.Series
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "시리즈 생성 응답")
data class CreateSeriesResponse(
    @field:Schema(
        description = "생성한 시리즈 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val id: UUID,
) {
    companion object {
        fun from(series: Series): CreateSeriesResponse =
            CreateSeriesResponse(
                id = series.id!!,
            )
    }
}
