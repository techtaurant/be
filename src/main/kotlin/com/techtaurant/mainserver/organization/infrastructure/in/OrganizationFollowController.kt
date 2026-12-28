package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationFollowService
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
@Validated
class OrganizationFollowController(
    private val organizationFollowService: OrganizationFollowService,
) : OrganizationFollowControllerDocs {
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
}
