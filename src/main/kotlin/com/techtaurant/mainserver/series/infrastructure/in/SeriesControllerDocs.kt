package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesResponse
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
}
