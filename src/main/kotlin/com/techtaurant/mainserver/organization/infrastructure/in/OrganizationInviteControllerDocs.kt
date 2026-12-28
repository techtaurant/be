package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.ReceivedOrganizationInviteResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationInviteControllerDocs {
    @Operation(
        summary = "내가 받은 조직 초대 목록",
        description = "현재 로그인한 사용자가 받은 초대 중 아직 수락·거절·취소되지 않았고 만료되지 않은 초대를 초대받은 순서대로 봅니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true)
    fun getReceivedPendingInvites(
        @Parameter(hidden = true) userId: UUID,
    ): ApiResponse<List<ReceivedOrganizationInviteResponse>>

    @Operation(
        summary = "조직 초대 수락",
        description = "초대받은 사용자가 대기 중인 초대를 수락하고 초대에 적힌 역할의 조직 멤버가 됩니다. 만료 시각이 지난 초대는 수락할 수 없습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "수락 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_INVITE_INVITEE_MISMATCH,
            OrganizationStatus.ORGANIZATION_INVITE_EXPIRED,
        ],
        includeAuthenticationErrors = true,
    )
    fun acceptInvite(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "수락할 초대 ID") inviteId: UUID,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 초대 거절",
        description = "초대받은 사용자가 대기 중인 초대를 거절합니다. 만료 시각이 지난 초대는 거절할 수 없습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "거절 성공")
    @ApiErrorResponses(
        organizations = [
            OrganizationStatus.ORGANIZATION_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND,
            OrganizationStatus.ORGANIZATION_INVITE_INVITEE_MISMATCH,
            OrganizationStatus.ORGANIZATION_INVITE_EXPIRED,
        ],
        includeAuthenticationErrors = true,
    )
    fun declineInvite(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "거절할 초대 ID") inviteId: UUID,
    ): ApiResponse<Unit>
}
