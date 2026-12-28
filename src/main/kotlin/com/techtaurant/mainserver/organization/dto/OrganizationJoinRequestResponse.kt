package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "대기 중인 조직 가입 요청 응답")
data class OrganizationJoinRequestResponse(
    @field:Schema(description = "가입 요청 ID", example = "01234567-89ab-cdef-0123-456789abcdef", requiredMode = Schema.RequiredMode.REQUIRED)
    val joinRequestId: UUID,
    @field:Schema(
        description = "가입을 요청한 사용자 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val requesterUserId: UUID,
    @field:Schema(description = "가입을 요청한 사용자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val requesterName: String,
    @field:Schema(
        description = "가입을 요청한 사용자의 프로필 이미지 URL. 서비스에 올린 이미지는 URL이 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val requesterProfileImageUrl: String,
    @field:Schema(
        description = "요청할 때 남긴 메시지. 남기지 않았으면 null",
        example = "백엔드 개발자입니다. 함께 글을 쓰고 싶어요",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val message: String?,
    @field:Schema(
        description = "요청한 시각. 30일 동안 처리하지 않으면 목록에서 빠집니다",
        example = "2026-12-10T09:30:00Z",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val requestedAt: Instant,
) {
    companion object {
        fun from(
            joinRequest: OrganizationJoinRequest,
            requesterProfile: UserProfileImageResponse,
        ): OrganizationJoinRequestResponse =
            OrganizationJoinRequestResponse(
                joinRequestId = joinRequest.id!!,
                requesterUserId = requesterProfile.userId,
                requesterName = requesterProfile.authorName,
                requesterProfileImageUrl = requesterProfile.profileImageUrl,
                message = joinRequest.message,
                requestedAt = joinRequest.createdAt,
            )
    }
}
