package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationInviteService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInvitesRequest
import com.techtaurant.mainserver.organization.dto.OrganizationInviteCandidateResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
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
class OrganizationInviteManagementController(
    private val organizationInviteService: OrganizationInviteService,
) : OrganizationInviteManagementControllerDocs {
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
        @RequestParam
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        keyword: String,
    ): ApiResponse<List<OrganizationInviteCandidateResponse>> {
        return ApiResponse.ok(organizationInviteService.getInviteCandidates(userId, organizationId, keyword))
    }
}
