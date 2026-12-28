package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationInviteResult
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "사용자별 조직 초대 결과")
data class CreateOrganizationInviteResponse(
    @field:Schema(
        description = "초대할 사용자 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val inviteeUserId: UUID,
    @field:Schema(
        description = "초대 결과. INVITED는 새로 초대함, ALREADY_MEMBER·ALREADY_INVITED는 이미 멤버이거나 대기 중인 초대가 있어 건너뜀",
        example = "INVITED",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val result: OrganizationInviteResult,
)
