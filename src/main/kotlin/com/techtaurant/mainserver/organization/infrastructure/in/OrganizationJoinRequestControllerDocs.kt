package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.CreateOrganizationJoinRequestRequest
import com.techtaurant.mainserver.organization.dto.OrganizationJoinRequestResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationJoinRequestControllerDocs {
    @Operation(
        summary = "조직 가입 요청 보내기",
        description = "멤버가 아닌 사용자가 가입 요청을 받는 조직에 가입을 요청하고 조직 관리자 모두에게 알립니다. 본문은 생략할 수 있습니다. 30일 동안 처리되지 않은 요청은 대기 요청으로 보지 않아 다시 보낼 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "요청 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ALREADY_MEMBER,
            OrganizationStatus.ORGANIZATION_NOT_ACCEPTING_JOIN_REQUESTS,
            OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_EXISTS,
        ],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun createJoinRequest(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Valid request: CreateOrganizationJoinRequestRequest?,
    ): ApiResponse<Unit>

    @Operation(summary = "내 조직 가입 요청 취소", description = "로그인한 사용자가 이 조직에 보낸 대기 중인 가입 요청을 취소합니다")
    @SwaggerApiResponse(responseCode = "204", description = "취소 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun cancelMyJoinRequest(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    )

    @Operation(
        summary = "조직 가입 요청 대기 목록",
        description = "조직 관리자가 요청한 지 30일이 지나지 않은 대기 중인 가입 요청을 최근 요청부터 봅니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED],
        includeAuthenticationErrors = true,
    )
    fun getPendingJoinRequests(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    ): ApiResponse<List<OrganizationJoinRequestResponse>>

    @Operation(
        summary = "조직 가입 요청 승인",
        description = "조직 관리자가 대기 중인 가입 요청을 승인합니다. 요청한 사람은 MEMBER가 되어 알림을 받고, 그 사람의 이 조직 대기 초대는 취소됩니다. 이미 멤버이면 요청만 정리합니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "승인 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED,
        ],
        includeAuthenticationErrors = true,
    )
    fun approveJoinRequest(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "승인할 가입 요청 ID") joinRequestId: UUID,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 가입 요청 거절",
        description = "조직 관리자가 대기 중인 가입 요청을 거절합니다. 요청한 사람에게는 알리지 않습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "거절 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED,
        ],
        includeAuthenticationErrors = true,
    )
    fun rejectJoinRequest(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "거절할 가입 요청 ID") joinRequestId: UUID,
    ): ApiResponse<Unit>
}
