package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationOpenApiControllerDocs {
    @Operation(
        summary = "조직 프로필 조회",
        description = "조직의 이름, 소개, 멤버 수, 팔로워 수와 보는 사람의 역할·팔로우 여부를 조회합니다. 비로그인 사용자도 조회할 수 있으며 이때 viewerRole은 null, isFollowing은 false입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
    )
    fun getOrganization(
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(hidden = true) userId: UUID?,
    ): ApiResponse<OrganizationResponse>

    @Operation(
        summary = "조직 멤버 목록 조회",
        description = "조직의 멤버를 가입일 오름차순으로 조회합니다. 이름, 프로필 이미지, 조직 안의 역할, 가입 시각, 글 수를 돌려주며 비로그인 사용자도 조회할 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
    )
    fun getMembers(
        @Parameter(description = "조직 ID") organizationId: UUID,
    ): ApiResponse<List<OrganizationMemberResponse>>
}
