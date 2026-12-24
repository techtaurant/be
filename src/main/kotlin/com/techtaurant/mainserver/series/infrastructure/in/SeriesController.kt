package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.series.application.SeriesWriteService
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesResponse
import com.techtaurant.mainserver.series.dto.UpdateSeriesRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/series")
class SeriesController(
    private val seriesWriteService: SeriesWriteService,
) : SeriesControllerDocs {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createSeries(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: CreateSeriesRequest,
    ): ApiResponse<CreateSeriesResponse> {
        return ApiResponse.created(seriesWriteService.createSeries(userId, request))
    }

    @PatchMapping("/{seriesId}")
    override fun updateSeries(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
        @Valid @RequestBody request: UpdateSeriesRequest,
    ): ApiResponse<Unit> {
        seriesWriteService.updateSeries(userId, seriesId, request)
        return ApiResponse.ok(Unit)
    }

    @DeleteMapping("/{seriesId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun deleteSeries(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
    ) {
        seriesWriteService.deleteSeries(userId, seriesId)
    }
}
