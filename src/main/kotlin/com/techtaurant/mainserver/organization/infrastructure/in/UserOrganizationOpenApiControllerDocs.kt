package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.UserOrganizationResponse
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface UserOrganizationOpenApiControllerDocs {
    @Operation(
        summary = "사용자 소속 조직 목록",
        description =
            "사용자가 속한 조직의 이름, 로고와 그 사용자의 역할을 돌려줍니다. 관리자인 조직이 먼저 나오고, 같은 역할 안에서는 가입한 순서입니다. " +
                "속한 조직이 없으면 빈 배열이며, 비로그인 사용자도 조회할 수 있습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        users = [UserStatus.USER_NOT_FOUND],
    )
    fun getUserOrganizations(
        @Parameter(description = "사용자 ID") userId: UUID,
    ): ApiResponse<List<UserOrganizationResponse>>
}
