package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.organization.application.OrganizationReadService
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.post.application.CategoryReadService
import com.techtaurant.mainserver.post.application.PostListReadService
import com.techtaurant.mainserver.post.dto.CategoryResponse
import com.techtaurant.mainserver.post.dto.PostListItemResponse
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@Validated
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/organizations")
class OrganizationOpenApiController(
    private val organizationReadService: OrganizationReadService,
    private val categoryReadService: CategoryReadService,
    private val postListReadService: PostListReadService,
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
    override fun searchOrganizationCategories(
        @PathVariable organizationId: UUID,
        @RequestParam(required = false) path: String?,
        @AuthenticationPrincipal currentUserId: UUID?,
    ): ApiResponse<List<CategoryResponse>> {
        return ApiResponse.ok(categoryReadService.searchByOrganizationPath(organizationId, path, viewerId = currentUserId))
    }

    @GetMapping("/{organizationId}/posts")
    override fun getOrganizationPosts(
        @PathVariable organizationId: UUID,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @RequestParam(defaultValue = "ALL") period: PostPeriod,
        @RequestParam(defaultValue = "LATEST") sort: PostSortType,
        @RequestParam(required = false) categoryId: UUID?,
        @AuthenticationPrincipal currentUserId: UUID?,
    ): ApiResponse<CursorPageResponse<PostListItemResponse>> {
        return ApiResponse.ok(
            postListReadService.getOrganizationPosts(
                organizationId = organizationId,
                cursor = cursor,
                size = size,
                period = period,
                sortType = sort,
                categoryId = categoryId,
                currentUserId = currentUserId,
            ),
        )
    }
}
