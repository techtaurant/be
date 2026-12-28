package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.series.dto.SeriesDetailResponse
import com.techtaurant.mainserver.series.dto.SeriesListItemResponse
import com.techtaurant.mainserver.series.dto.SeriesNavigationResponse
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "시리즈", description = "시리즈 API")
interface SeriesReadOpenApiControllerDocs {
    @Operation(
        summary = "사용자 시리즈 목록",
        description =
            "사용자의 개인 시리즈를 최근 업데이트 순으로 돌려줍니다. 글 수와 표지는 보는 사람에게 보이는 글(공개 글과 본인의 비공개 글, 차단한 작성자 제외)로 셉니다. " +
                "보이는 글이 없는 시리즈는 주인에게만 보입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(users = [UserStatus.USER_NOT_FOUND])
    fun getUserSeries(
        @Parameter(description = "사용자 ID") userId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<List<SeriesListItemResponse>>

    @Operation(
        summary = "조직 시리즈 목록",
        description =
            "조직 시리즈를 최근 업데이트 순으로 돌려줍니다. 글 수와 표지는 보는 사람에게 보이는 글(공개 글과 본인의 비공개 글, 차단한 작성자 제외)로 셉니다. " +
                "보이는 글이 없는 시리즈는 그 조직 멤버에게만 보입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND])
    fun getOrganizationSeries(
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<List<SeriesListItemResponse>>

    @Operation(
        summary = "시리즈 상세",
        description =
            "시리즈 헤더 정보와 시리즈 순서대로 정렬한 글 목록을 돌려줍니다. 글은 보는 사람에게 보이는 글(공개 글과 본인의 비공개 글, 차단한 작성자 제외)만 담습니다. " +
                "보이는 글이 없는 시리즈는 글을 담을 수 있는 사람(개인 시리즈의 주인, 조직 시리즈의 그 조직 멤버)이 아니면 404입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(series = [SeriesStatus.SERIES_NOT_FOUND])
    fun getSeriesDetail(
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<SeriesDetailResponse>

    @Operation(
        summary = "글이 담긴 시리즈 내비게이션",
        description =
            "글이 담긴 시리즈마다 지금 글의 위치·전체 글 수와 모든 글, 앞뒤 글 최대 2개씩을 시리즈 순서대로 돌려줍니다. 글마다 읽는 시간이 있습니다. " +
                "위치와 글 수는 보는 사람에게 보이는 글(공개 글과 본인의 비공개 글, 차단한 작성자 제외)로 세며, 지금 글이 보이는 글에서 빠진 시리즈는 넣지 않습니다. " +
                "시리즈는 만든 순서로 정렬합니다. 글 상세를 볼 수 없으면 글 상세와 같은 404나 410입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(posts = [PostStatus.POST_NOT_FOUND, PostStatus.POST_DELETED])
    fun getPostSeriesNavigations(
        @Parameter(description = "게시물 ID") postId: UUID,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<List<SeriesNavigationResponse>>
}
