package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.enums.OrganizationInviteCandidateState
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "조직 초대 후보 응답")
data class OrganizationInviteCandidateResponse(
    @field:Schema(description = "사용자 ID", example = "01234567-89ab-cdef-0123-456789abcdef", requiredMode = Schema.RequiredMode.REQUIRED)
    val userId: UUID,
    @field:Schema(description = "사용자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "프로필 이미지 URL. 서비스에 올린 이미지는 URL이 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val profileImageUrl: String,
    @field:Schema(
        description = "초대 가능 여부. ALREADY_MEMBER·ALREADY_INVITED이면 초대 모달에서 이미 멤버·초대 대기 중으로 표시합니다",
        example = "INVITABLE",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val state: OrganizationInviteCandidateState,
)
