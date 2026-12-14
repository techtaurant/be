package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationMemberRoleRequest
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationMemberControllerDocs {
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
