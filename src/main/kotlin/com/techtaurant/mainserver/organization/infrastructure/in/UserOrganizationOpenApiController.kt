package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.organization.application.OrganizationReadService
import com.techtaurant.mainserver.organization.dto.UserOrganizationResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

// 사용자 프로필에서 그 사용자가 속한 조직을 보여 주는 API라 조직 경로가 아닌 사용자 경로 아래에 둔다.
@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX)
class UserOrganizationOpenApiController(
    private val organizationReadService: OrganizationReadService,
) : UserOrganizationOpenApiControllerDocs {
    @GetMapping("/users/{userId}/organizations")
    override fun getUserOrganizations(
        @PathVariable userId: UUID,
    ): ApiResponse<List<UserOrganizationResponse>> {
        return ApiResponse.ok(organizationReadService.getUserOrganizations(userId))
    }
}
