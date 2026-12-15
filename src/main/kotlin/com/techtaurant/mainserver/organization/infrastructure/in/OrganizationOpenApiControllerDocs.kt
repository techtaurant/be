package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.dto.CategoryResponse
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

    @Operation(
        summary = "조직 카테고리 path prefix 검색",
        description =
            "조직 글이 쓰는 카테고리와 그 상위 카테고리를 path prefix로 검색합니다. 사용자 카테고리 검색과 같은 응답이며, " +
                "각 카테고리와 그 하위 카테고리에 속한 게시물 개수도 함께 제공합니다. " +
                "path가 없으면 전체 카테고리를 반환하고, 비로그인 사용자도 조회할 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND],
    )
    fun searchCategories(
        @Parameter(description = "조직 ID") organizationId: UUID,
        @Parameter(description = "카테고리 path prefix (해당 경로로 시작하는 카테고리 검색)", example = "java/spring") path: String?,
    ): ApiResponse<List<CategoryResponse>>
}
