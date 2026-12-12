package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.series.application.SeriesPostService
import com.techtaurant.mainserver.series.application.SeriesWriteService
import com.techtaurant.mainserver.series.dto.AddSeriesPostsRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesResponse
import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.dto.UpdateSeriesPostOrderRequest
import com.techtaurant.mainserver.series.dto.UpdateSeriesRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/series")
class SeriesController(
    private val seriesWriteService: SeriesWriteService,
    private val seriesPostService: SeriesPostService,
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

    @PostMapping("/{seriesId}/posts")
    override fun addSeriesPosts(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
        @Valid @RequestBody request: AddSeriesPostsRequest,
    ): ApiResponse<Unit> {
        seriesPostService.addPosts(userId, seriesId, request.postIds)
        return ApiResponse.ok(Unit)
    }

    @DeleteMapping("/{seriesId}/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun removeSeriesPost(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
        @PathVariable postId: UUID,
    ) {
        seriesPostService.removePost(userId, seriesId, postId)
    }

    @PutMapping("/{seriesId}/posts/order")
    override fun updateSeriesPostOrder(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
        @RequestBody request: UpdateSeriesPostOrderRequest,
    ): ApiResponse<Unit> {
        seriesPostService.updatePostOrder(userId, seriesId, request.postIds)
        return ApiResponse.ok(Unit)
    }

    @GetMapping("/{seriesId}/candidate-posts")
    override fun getSeriesCandidatePosts(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable seriesId: UUID,
        @RequestParam(required = false) keyword: String?,
    ): ApiResponse<List<SeriesCandidatePostResponse>> {
        return ApiResponse.ok(seriesPostService.getCandidatePosts(userId, seriesId, keyword))
    }
}
