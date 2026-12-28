package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInvitesRequest
import com.techtaurant.mainserver.organization.dto.OrganizationInviteCandidateResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationInviteManagementControllerDocs {
    @Operation(
        summary = "조직 초대 보내기",
        description =
            "조직 관리자가 사용자들을 역할과 함께 초대합니다. 초대는 7일 뒤 만료됩니다. " +
                "이미 멤버이거나 대기 중인 초대가 있는 사용자는 건너뛰고, 사용자별 결과를 요청 순서대로 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "초대 처리 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun createInvites(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Valid request: CreateOrganizationInvitesRequest,
    ): ApiResponse<List<CreateOrganizationInviteResponse>>

    @Operation(
        summary = "대기 중인 조직 초대 목록",
        description = "조직 관리자가 아직 수락·거절·취소되지 않았고 만료되지 않은 초대를 초대한 순서대로 봅니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED],
        includeAuthenticationErrors = true,
    )
    fun getPendingInvites(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    ): ApiResponse<List<OrganizationInviteResponse>>

    @Operation(summary = "조직 초대 취소", description = "조직 관리자가 대기 중인 초대를 취소합니다")
    @SwaggerApiResponse(responseCode = "204", description = "취소 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
            OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND,
        ],
        includeAuthenticationErrors = true,
    )
    fun cancelInvite(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "취소할 초대 ID") inviteId: UUID,
    )

    @Operation(
        summary = "조직 초대 후보 검색",
        description =
            "조직 관리자가 초대 모달에서 사용자를 이름이나 아이디로 검색합니다. 검색어와 비슷한 순서로 20명까지 돌려주고, " +
                "사용자마다 이미 멤버인지, 대기 중인 초대나 가입 요청이 있는지 알려 줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "검색 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun getInviteCandidates(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "이름이나 아이디 검색어. 대소문자를 구분하지 않고 부분 일치로 찾습니다")
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        keyword: String,
    ): ApiResponse<List<OrganizationInviteCandidateResponse>>
}
