package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.series.dto.AddSeriesPostsRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesResponse
import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.dto.UpdateSeriesPostRanksRequest
import com.techtaurant.mainserver.series.dto.UpdateSeriesRequest
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "시리즈", description = "시리즈 API")
interface SeriesControllerDocs {
    @Operation(
        summary = "시리즈 생성",
        description = "organizationId를 보내면 그 조직의 시리즈를, 생략하면 본인의 개인 시리즈를 만듭니다. 조직 시리즈는 그 조직 멤버만 만들 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "생성 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun createSeries(
        @Parameter(hidden = true) userId: UUID,
        @Valid request: CreateSeriesRequest,
    ): ApiResponse<CreateSeriesResponse>

    @Operation(
        summary = "시리즈 수정",
        description =
            "시리즈 이름·소개를 수정합니다. 보내지 않은 항목은 바꾸지 않습니다. " +
                "개인 시리즈는 주인만, 조직 시리즈는 그 조직 멤버인 만든 사람 또는 조직 관리자가 수정합니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "수정 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun updateSeries(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        @Valid request: UpdateSeriesRequest,
    ): ApiResponse<Unit>

    @Operation(
        summary = "시리즈 삭제",
        description =
            "시리즈를 지웁니다. 담긴 글은 지우지 않습니다. 개인 시리즈는 주인만, 조직 시리즈는 그 조직 멤버인 만든 사람 또는 조직 관리자가 지웁니다. " +
                "조직 관리자가 남이 만든 시리즈를 지우면 만든 사람에게 관리자 삭제 알림을 보냅니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES],
        includeAuthenticationErrors = true,
    )
    fun deleteSeries(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
    )

    @Operation(
        summary = "시리즈 글 추가",
        description =
            "글을 보낸 순서대로 시리즈 맨 뒤에 담습니다. 이미 담긴 글은 건너뜁니다. " +
                "조직 시리즈는 그 조직 멤버 누구나 그 조직의 발행 글을, 개인 시리즈는 주인만 자기가 쓰거나 공동 저자로 참여한 개인 발행 글을 담습니다. " +
                "담을 수 없는 글이 하나라도 있으면 아무것도 담지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "추가 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        posts = [PostStatus.POST_NOT_FOUND],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES, SeriesStatus.SERIES_POST_NOT_ALLOWED],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun addSeriesPosts(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        @Valid request: AddSeriesPostsRequest,
    ): ApiResponse<Unit>

    @Operation(
        summary = "시리즈 글 빼기",
        description = "시리즈에서 글을 뺍니다. 글은 지우지 않습니다. 조직 시리즈는 그 조직 멤버 누구나, 개인 시리즈는 주인만 뺍니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "빼기 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES, SeriesStatus.SERIES_POST_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun removeSeriesPost(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        @Parameter(description = "뺄 글 ID") postId: UUID,
    )

    @Operation(
        summary = "시리즈 글 순서 변경",
        description =
            "순서를 바꾼 글의 새 LexoRank만 받아 고칩니다. 보내지 않은 글은 순서가 그대로라, 보는 사람에게 보이지 않는 글도 제자리를 지킵니다. " +
                "rank가 겹쳐도 되며 같은 rank는 글 ID 순으로 정렬합니다. 시리즈에 담기지 않은 글이 섞여 있으면 404, 같은 글을 두 번 보내면 400을 반환하고 아무것도 바꾸지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "순서 변경 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        series = [
            SeriesStatus.SERIES_NOT_FOUND,
            SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES,
            SeriesStatus.SERIES_POST_NOT_FOUND,
            SeriesStatus.SERIES_POST_RANK_DUPLICATED,
        ],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun updateSeriesPostRanks(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        request: UpdateSeriesPostRanksRequest,
    ): ApiResponse<Unit>

    @Operation(
        summary = "시리즈에 추가할 글 후보 조회",
        description =
            "글 추가 모달에서 담을 수 있는 발행 글을 최신순으로 보여 줍니다. 글마다 이미 이 시리즈에 있는지, 다른 시리즈 몇 개에 담겼는지 알려 줍니다. " +
                "글을 담을 수 있는 사람(조직 시리즈는 그 조직 멤버, 개인 시리즈는 주인)만 조회합니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES],
        includeAuthenticationErrors = true,
    )
    fun getSeriesCandidatePosts(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "시리즈 ID") seriesId: UUID,
        @Parameter(description = "글 제목 검색어. 대소문자를 구분하지 않고 부분 일치로 찾으며, 생략하면 전부 보여 줍니다") keyword: String?,
    ): ApiResponse<List<SeriesCandidatePostResponse>>
}
