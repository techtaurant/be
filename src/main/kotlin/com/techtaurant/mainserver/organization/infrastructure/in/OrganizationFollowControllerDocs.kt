package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationFollowControllerDocs {
    @Operation(
        summary = "조직 팔로우",
        description = "현재 로그인한 사용자가 조직을 팔로우합니다. 이미 팔로우 중이어도 같은 응답을 돌려줍니다. 팔로워 수와 팔로우 여부는 조직 프로필 조회로 받습니다",
    )
    @SwaggerApiResponse(responseCode = "201", description = "팔로우 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
        users = [UserStatus.USER_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun followOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    ): ApiResponse<Unit>

    @Operation(
        summary = "조직 팔로우 취소",
        description = "현재 로그인한 사용자가 조직 팔로우를 취소합니다. 팔로우하지 않은 조직이어도 성공으로 처리합니다",
    )
    @SwaggerApiResponse(responseCode = "204", description = "팔로우 취소 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
        includeAuthenticationErrors = true,
    )
    fun unfollowOrganization(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "조직 ID") organizationId: UUID,
    )
}
