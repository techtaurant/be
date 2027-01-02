package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "대기 중인 조직 초대 응답")
data class OrganizationInviteResponse(
    @field:Schema(description = "초대 ID", example = "01234567-89ab-cdef-0123-456789abcdef", requiredMode = Schema.RequiredMode.REQUIRED)
    val inviteId: UUID,
    @field:Schema(description = "초대받은 사용자 요약", requiredMode = Schema.RequiredMode.REQUIRED)
    val invitee: UserSummaryResponse,
    @field:Schema(description = "초대한 관리자 요약", requiredMode = Schema.RequiredMode.REQUIRED)
    val inviter: UserSummaryResponse,
    @field:Schema(description = "수락하면 받을 조직 역할", example = "MEMBER", requiredMode = Schema.RequiredMode.REQUIRED)
    val role: OrganizationRole,
    @field:Schema(description = "초대한 시각", example = "2026-12-10T09:30:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val invitedAt: Instant,
    @field:Schema(
        description = "초대가 만료되는 시각. 남은 기간은 이 값으로 계산합니다",
        example = "2026-12-17T09:30:00Z",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val expiresAt: Instant,
) {
    companion object {
        fun from(
            invite: OrganizationInvite,
            invitee: UserSummaryResponse,
            inviter: UserSummaryResponse,
        ): OrganizationInviteResponse =
            OrganizationInviteResponse(
                inviteId = invite.id!!,
                invitee = invitee,
                inviter = inviter,
                role = invite.role,
                invitedAt = invite.createdAt,
                expiresAt = invite.expiresAt,
            )
    }
}
