package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationJoinRequestService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationJoinRequestRequest
import com.techtaurant.mainserver.organization.dto.OrganizationJoinRequestResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
@Validated
class OrganizationJoinRequestController(
    private val organizationJoinRequestService: OrganizationJoinRequestService,
) : OrganizationJoinRequestControllerDocs {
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
