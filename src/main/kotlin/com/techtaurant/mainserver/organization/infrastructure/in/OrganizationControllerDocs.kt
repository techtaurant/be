package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInvitesRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationJoinRequestRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteCandidateResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.OrganizationJoinRequestResponse
import com.techtaurant.mainserver.organization.dto.OrganizationNameAvailabilityResponse
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationMemberRoleRequest
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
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
        summary = "조직 이름 사용 가능 여부 확인",
        description =
            "조직 만들기·수정 화면에서 입력한 이름을 다른 조직이 쓰고 있는지 확인합니다. 조직 생성·수정과 같은 기준으로 앞뒤 공백을 빼고 대소문자를 무시해 비교합니다. " +
                "이름 길이 규칙은 검사하지 않으며, 수정 화면에서는 excludeOrganizationId에 지금 조직 ID를 보내 자기 이름을 중복으로 보지 않게 합니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "확인 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    fun getNameAvailability(
        @Parameter(description = "확인할 조직 이름") @NotBlank name: String,
        @Parameter(description = "비교에서 뺄 조직 ID. 조직 수정 화면에서 지금 조직의 ID를 보냅니다") excludeOrganizationId: UUID?,
    ): ApiResponse<OrganizationNameAvailabilityResponse>

    @Operation(
        summary = "조직 정보 수정",
        description = "조직 관리자가 이름·소개·로고·가입 요청 받기 설정을 수정합니다. 보내지 않은 항목은 바꾸지 않고, logoAttachmentId는 UUID면 교체하고 빈 문자열이면 지웁니다",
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
        description = "조직 관리자가 초대 모달에서 사용자를 이름으로 검색합니다. 사용자마다 이미 멤버인지, 대기 중인 초대가 있는지 알려 줍니다",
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
        @Parameter(description = "검색할 사용자 이름. 대소문자를 구분하지 않고 부분 일치로 찾습니다") @NotBlank name: String,
    ): ApiResponse<List<OrganizationInviteCandidateResponse>>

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
