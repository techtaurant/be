package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationReadService
import com.techtaurant.mainserver.organization.dto.OrganizationNameAvailabilityResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.NotBlank
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/organizations")
@Validated
class OrganizationReadController(
    private val organizationReadService: OrganizationReadService,
) : OrganizationReadControllerDocs {
    @GetMapping("/name-availability")
    override fun getNameAvailability(
        @NotBlank @RequestParam name: String,
        @RequestParam(required = false) excludeOrganizationId: UUID?,
    ): ApiResponse<OrganizationNameAvailabilityResponse> {
        return ApiResponse.ok(organizationReadService.getNameAvailability(name, excludeOrganizationId))
    }
}
