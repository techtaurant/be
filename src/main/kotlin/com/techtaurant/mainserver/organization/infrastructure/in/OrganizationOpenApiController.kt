package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationReadService
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.post.application.CategoryReadService
import com.techtaurant.mainserver.post.dto.CategoryResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/organizations")
class OrganizationOpenApiController(
    private val organizationReadService: OrganizationReadService,
    private val categoryReadService: CategoryReadService,
) : OrganizationOpenApiControllerDocs {
    @GetMapping("/{organizationId}")
    override fun getOrganization(
        @PathVariable organizationId: UUID,
        @AuthenticationPrincipal userId: UUID?,
    ): ApiResponse<OrganizationResponse> {
        return ApiResponse.ok(organizationReadService.getOrganization(organizationId, userId))
    }

    @GetMapping("/{organizationId}/members")
    override fun getMembers(
        @PathVariable organizationId: UUID,
    ): ApiResponse<List<OrganizationMemberResponse>> {
        return ApiResponse.ok(organizationReadService.getMembers(organizationId))
    }

    @GetMapping("/{organizationId}/categories")
    override fun searchCategories(
        @PathVariable organizationId: UUID,
        @RequestParam(required = false) path: String?,
    ): ApiResponse<List<CategoryResponse>> {
        return ApiResponse.ok(categoryReadService.searchByOrganizationPath(organizationId, path))
    }
}
