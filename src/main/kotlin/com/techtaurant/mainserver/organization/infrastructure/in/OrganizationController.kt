package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationFollowService
import com.techtaurant.mainserver.organization.application.OrganizationMemberService
import com.techtaurant.mainserver.organization.application.OrganizationWriteService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationResponse
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationMemberRoleRequest
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
class OrganizationController(
    private val organizationWriteService: OrganizationWriteService,
    private val organizationFollowService: OrganizationFollowService,
    private val organizationMemberService: OrganizationMemberService,
) : OrganizationControllerDocs {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createOrganization(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: CreateOrganizationRequest,
    ): ApiResponse<CreateOrganizationResponse> {
        return ApiResponse.created(organizationWriteService.createOrganization(userId, request))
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
}
