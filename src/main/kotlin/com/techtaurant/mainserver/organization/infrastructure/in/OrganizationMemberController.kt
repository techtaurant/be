package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationMemberService
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationMemberRoleRequest
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
@Validated
class OrganizationMemberController(
    private val organizationMemberService: OrganizationMemberService,
) : OrganizationMemberControllerDocs {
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
