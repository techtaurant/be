package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationResponse
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationMemberRoleRequest
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationControllerDocs {
    @Operation(
        summary = "조직 생성",
        description = "조직을 만들고 만든 사람을 그 조직의 관리자(ADMIN)로 등록합니다. 조직 이름은 대소문자를 구분하지 않고 겹칠 수 없습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "생성 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun createOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Valid request: CreateOrganizationRequest,
    ): ApiResponse<CreateOrganizationResponse>

    @Operation(
        summary = "조직 정보 수정",
        description = "조직 관리자가 이름·소개·로고를 수정합니다. 보내지 않은 항목은 바꾸지 않고, logoAttachmentId는 UUID면 교체하고 빈 문자열이면 지웁니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "수정 성공")
    @ApiErrorResponses(
        defaults = [DefaultStatus.BAD_REQUEST, DefaultStatus.NOT_FOUND],
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS,
        ],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun updateOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Valid request: UpdateOrganizationRequest,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 팔로우",
        description = "현재 로그인한 사용자가 조직을 팔로우합니다. 이미 팔로우 중이어도 같은 응답을 돌려줍니다. 팔로워 수와 팔로우 여부는 조직 프로필 조회로 받습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "팔로우 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun followOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 팔로우 취소",
        description = "현재 로그인한 사용자가 조직 팔로우를 취소합니다. 팔로우하지 않은 조직이어도 성공으로 처리합니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "팔로우 취소 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun unfollowOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    )

    @Operation(
        summary = "조직 멤버 역할 변경",
        description = "조직 관리자가 멤버의 역할을 바꿉니다. 본인 역할도 바꿀 수 있지만, 조직의 마지막 관리자는 강등할 수 없습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "역할 변경 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED,
        ],
        includeAuthenticationErrors = true,
    )
    fun updateMemberRole(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "역할을 바꿀 멤버의 사용자 ID") targetUserId: UUID,
        request: UpdateOrganizationMemberRoleRequest,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 멤버 내보내기·탈퇴",
        description = "조직 관리자가 멤버를 내보내거나, 멤버가 본인 사용자 ID로 요청해 조직에서 탈퇴합니다. 조직의 마지막 관리자는 내보내거나 탈퇴할 수 없습니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "내보내기·탈퇴 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED,
        ],
        includeAuthenticationErrors = true,
    )
    fun deleteMember(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "내보낼 멤버의 사용자 ID. 본인 사용자 ID면 탈퇴입니다") targetUserId: UUID,
    )
}
