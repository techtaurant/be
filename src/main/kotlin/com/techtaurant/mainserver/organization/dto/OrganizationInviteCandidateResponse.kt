package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationInviteCandidateState
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "조직 초대 후보 응답")
data class OrganizationInviteCandidateResponse(
    @field:Schema(description = "초대 후보의 사용자 요약", requiredMode = Schema.RequiredMode.REQUIRED)
    val user: UserSummaryResponse,
    @field:Schema(
        description = "초대 가능 여부. 이미 멤버이거나, 대기 중인 초대나 가입 요청이 있으면 INVITABLE이 아닙니다",
        example = "INVITABLE",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val state: OrganizationInviteCandidateState,
)
