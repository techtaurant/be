package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.series.application.SeriesReadService
import com.techtaurant.mainserver.series.dto.SeriesDetailResponse
import com.techtaurant.mainserver.series.dto.SeriesListItemResponse
import com.techtaurant.mainserver.series.dto.SeriesNavigationResponse
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX)
class SeriesReadOpenApiController(
    private val seriesReadService: SeriesReadService,
) : SeriesReadOpenApiControllerDocs {
    @GetMapping("/users/{userId}/series")
    override fun getUserSeries(
        @PathVariable userId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<List<SeriesListItemResponse>> {
        return ApiResponse.ok(seriesReadService.getUserSeries(userId, viewerId))
    }

    @GetMapping("/organizations/{organizationId}/series")
    override fun getOrganizationSeries(
        @PathVariable organizationId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<List<SeriesListItemResponse>> {
        return ApiResponse.ok(seriesReadService.getOrganizationSeries(organizationId, viewerId))
    }

    @GetMapping("/series/{seriesId}")
    override fun getSeriesDetail(
        @PathVariable seriesId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<SeriesDetailResponse> {
        return ApiResponse.ok(seriesReadService.getSeriesDetail(seriesId, viewerId))
    }

    @GetMapping("/posts/{postId}/series-navigation")
    override fun getPostSeriesNavigations(
        @PathVariable postId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<List<SeriesNavigationResponse>> {
        return ApiResponse.ok(seriesReadService.getPostSeriesNavigations(postId, viewerId))
    }
}
