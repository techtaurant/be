package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.util.UUID

@Schema(description = "조직 초대 보내기 요청")
data class CreateOrganizationInvitesRequest(
    @field:NotEmpty(message = "초대할 사용자를 한 명 이상 선택해야 합니다")
    @field:Size(max = 100, message = "한 번에 최대 100명까지 초대할 수 있습니다")
    @field:Schema(
        description = "초대할 사용자 ID 목록. 1~100개이며 같은 ID는 한 번만 처리합니다",
        example = "[\"01234567-89ab-cdef-0123-456789abcdef\"]",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val inviteeUserIds: List<UUID>,
    @field:Schema(
        description = "초대받은 사용자가 수락하면 받을 조직 역할",
        example = "MEMBER",
        allowableValues = ["ADMIN", "MEMBER"],
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val role: OrganizationRole,
)
