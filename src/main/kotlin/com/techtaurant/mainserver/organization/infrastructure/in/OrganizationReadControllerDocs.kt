package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.dto.OrganizationNameAvailabilityResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.NotBlank
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "조직", description = "조직 API")
interface OrganizationReadControllerDocs {
    @Operation(
        summary = "조직 이름 사용 가능 여부 확인",
        description =
            "조직 만들기·수정 화면에서 입력한 이름을 다른 조직이 쓰고 있는지 확인합니다. 조직 생성·수정과 같은 기준으로 앞뒤 공백을 빼고 대소문자를 무시해 비교합니다. " +
                "이름 길이 규칙은 검사하지 않으며, 수정 화면에서는 excludeOrganizationId에 지금 조직 ID를 보내 자기 이름을 중복으로 보지 않게 합니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "확인 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    fun getNameAvailability(
        @Parameter(description = "확인할 조직 이름") @NotBlank name: String,
        @Parameter(description = "비교에서 뺄 조직 ID. 조직 수정 화면에서 지금 조직의 ID를 보냅니다") excludeOrganizationId: UUID?,
    ): ApiResponse<OrganizationNameAvailabilityResponse>
}
