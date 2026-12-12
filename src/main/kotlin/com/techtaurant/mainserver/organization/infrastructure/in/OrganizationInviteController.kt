package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationInviteService
import com.techtaurant.mainserver.organization.dto.ReceivedOrganizationInviteResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

// 관리자가 조직 경로 아래에서 다루는 초대와 달리, 초대받은 사람이 자기 초대를 보고 수락·거절하는 API다.
@RestController
@RequestMapping(SecurityConstants.API_PREFIX)
class OrganizationInviteController(
    private val organizationInviteService: OrganizationInviteService,
) : OrganizationInviteControllerDocs {
    @GetMapping("/users/me/organization-invites")
    override fun getReceivedPendingInvites(
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<List<ReceivedOrganizationInviteResponse>> {
        return ApiResponse.ok(organizationInviteService.getReceivedPendingInvites(userId))
    }

    @PostMapping("/organization-invites/{inviteId}/accept")
    override fun acceptInvite(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable inviteId: UUID,
    ): ApiResponse<Unit> {
        organizationInviteService.acceptInvite(userId, inviteId)
        return ApiResponse.ok(Unit)
    }

    @PostMapping("/organization-invites/{inviteId}/decline")
    override fun declineInvite(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable inviteId: UUID,
    ): ApiResponse<Unit> {
        organizationInviteService.declineInvite(userId, inviteId)
        return ApiResponse.ok(Unit)
    }
}
