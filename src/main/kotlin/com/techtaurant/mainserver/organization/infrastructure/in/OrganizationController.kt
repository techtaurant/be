package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationFollowService
import com.techtaurant.mainserver.organization.application.OrganizationInviteService
import com.techtaurant.mainserver.organization.application.OrganizationJoinRequestService
import com.techtaurant.mainserver.organization.application.OrganizationMemberService
import com.techtaurant.mainserver.organization.application.OrganizationReadService
import com.techtaurant.mainserver.organization.application.OrganizationWriteService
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
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
@Validated
class OrganizationController(
    private val organizationWriteService: OrganizationWriteService,
    private val organizationFollowService: OrganizationFollowService,
    private val organizationMemberService: OrganizationMemberService,
    private val organizationInviteService: OrganizationInviteService,
    private val organizationJoinRequestService: OrganizationJoinRequestService,
    private val organizationReadService: OrganizationReadService,
) : OrganizationControllerDocs {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createOrganization(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: CreateOrganizationRequest,
    ): ApiResponse<CreateOrganizationResponse> {
        return ApiResponse.created(organizationWriteService.createOrganization(userId, request))
    }

    @GetMapping("/name-availability")
    override fun getNameAvailability(
        @NotBlank @RequestParam name: String,
        @RequestParam(required = false) excludeOrganizationId: UUID?,
    ): ApiResponse<OrganizationNameAvailabilityResponse> {
        return ApiResponse.ok(organizationReadService.getNameAvailability(name, excludeOrganizationId))
    }

    @PatchMapping("/{organizationId}")
    override fun updateOrganization(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @Valid @RequestBody request: UpdateOrganizationRequest,
    ): ApiResponse<Unit> {
        organizationWriteService.updateOrganization(userId, organizationId, request)
        return ApiResponse.ok(Unit)
    }

    @PostMapping("/{organizationId}/follow")
    @ResponseStatus(HttpStatus.CREATED)
    override fun followOrganization(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
    ): ApiResponse<Unit> {
        organizationFollowService.follow(userId, organizationId)
        return ApiResponse.created(Unit)
    }

    @DeleteMapping("/{organizationId}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun unfollowOrganization(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
    ) {
        organizationFollowService.unfollow(userId, organizationId)
    }

    @PatchMapping("/{organizationId}/members/{targetUserId}")
    override fun updateMemberRole(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @PathVariable targetUserId: UUID,
        @RequestBody request: UpdateOrganizationMemberRoleRequest,
    ): ApiResponse<Unit> {
        organizationMemberService.updateMemberRole(userId, organizationId, targetUserId, request.role)
        return ApiResponse.ok(Unit)
    }

    @DeleteMapping("/{organizationId}/members/{targetUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun deleteMember(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @PathVariable targetUserId: UUID,
    ) {
        organizationMemberService.deleteMember(userId, organizationId, targetUserId)
    }

    @PostMapping("/{organizationId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    override fun createInvites(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @Valid @RequestBody request: CreateOrganizationInvitesRequest,
    ): ApiResponse<List<CreateOrganizationInviteResponse>> {
        return ApiResponse.created(organizationInviteService.createInvites(userId, organizationId, request))
    }

    @GetMapping("/{organizationId}/invites")
    override fun getPendingInvites(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
    ): ApiResponse<List<OrganizationInviteResponse>> {
        return ApiResponse.ok(organizationInviteService.getPendingInvites(userId, organizationId))
    }

    @DeleteMapping("/{organizationId}/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun cancelInvite(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @PathVariable inviteId: UUID,
    ) {
        organizationInviteService.cancelInvite(userId, organizationId, inviteId)
    }

    @GetMapping("/{organizationId}/invite-candidates")
    override fun getInviteCandidates(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @NotBlank @RequestParam name: String,
    ): ApiResponse<List<OrganizationInviteCandidateResponse>> {
        return ApiResponse.ok(organizationInviteService.getInviteCandidates(userId, organizationId, name))
    }

    @PostMapping("/{organizationId}/join-requests")
    @ResponseStatus(HttpStatus.CREATED)
    override fun createJoinRequest(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @Valid @RequestBody(required = false) request: CreateOrganizationJoinRequestRequest?,
    ): ApiResponse<Unit> {
        organizationJoinRequestService.createJoinRequest(userId, organizationId, request?.message)
        return ApiResponse.created(Unit)
    }

    @DeleteMapping("/{organizationId}/join-requests/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun cancelMyJoinRequest(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
    ) {
        organizationJoinRequestService.cancelMyJoinRequest(userId, organizationId)
    }

    @GetMapping("/{organizationId}/join-requests")
    override fun getPendingJoinRequests(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
    ): ApiResponse<List<OrganizationJoinRequestResponse>> {
        return ApiResponse.ok(organizationJoinRequestService.getPendingJoinRequests(userId, organizationId))
    }

    @PostMapping("/{organizationId}/join-requests/{joinRequestId}/approve")
    override fun approveJoinRequest(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @PathVariable joinRequestId: UUID,
    ): ApiResponse<Unit> {
        organizationJoinRequestService.approveJoinRequest(userId, organizationId, joinRequestId)
        return ApiResponse.ok(Unit)
    }

    @PostMapping("/{organizationId}/join-requests/{joinRequestId}/reject")
    override fun rejectJoinRequest(
        @AuthenticationPrincipal userId: UUID,
        @PathVariable organizationId: UUID,
        @PathVariable joinRequestId: UUID,
    ): ApiResponse<Unit> {
        organizationJoinRequestService.rejectJoinRequest(userId, organizationId, joinRequestId)
        return ApiResponse.ok(Unit)
    }
}
