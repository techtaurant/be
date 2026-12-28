package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationWriteService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationResponse
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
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
@Validated
class OrganizationWriteController(
    private val organizationWriteService: OrganizationWriteService,
) : OrganizationWriteControllerDocs {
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
}
