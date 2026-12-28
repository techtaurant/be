package com.techtaurant.mainserver.organization.dto

import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "조직 프로필 응답")
data class OrganizationResponse(
    @field:Schema(
        description = "조직 ID",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val id: UUID,
    @field:Schema(description = "조직 이름", example = "테크식당", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "조직 소개",
        example = "맛있는 기술 이야기를 나눕니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String?,
    @field:Schema(
        description = "조직 로고 다운로드 URL. 로고가 없으면 null이며, URL은 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/organizations/logo.png",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val logoUrl: String?,
    @field:Schema(description = "조직 글 수. 글과 조직이 연결되기 전까지는 항상 0", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    val postCount: Long,
    @field:Schema(description = "조직 멤버 수", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    val memberCount: Long,
    @field:Schema(
        description = "보는 사람의 조직 내 역할. 비로그인이거나 멤버가 아니면 null",
        example = "ADMIN",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val viewerRole: OrganizationRole?,
    @field:Schema(description = "조직 팔로워 수", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
    val followerCount: Long,
    @field:Schema(description = "보는 사람이 이 조직을 팔로우 중인지. 비로그인이면 false", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    val isFollowing: Boolean,
    @field:Schema(description = "조직이 비멤버의 가입 요청을 받는지", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    val isAcceptingJoinRequests: Boolean,
    @field:Schema(
        description = "보는 사람이 이 조직에 보낸 가입 요청 상태. 대기 중인 요청이 있으면 PENDING, 비로그인이거나 대기 중인 요청이 없으면 null",
        example = "PENDING",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
        allowableValues = ["PENDING"],
    )
    val viewerJoinRequestStatus: OrganizationJoinRequestStatus?,
) {
    companion object {
        fun from(
            organization: Organization,
            logoUrl: String?,
            memberCount: Long,
            viewerRole: OrganizationRole?,
            followerCount: Long,
            isFollowing: Boolean,
            viewerJoinRequestStatus: OrganizationJoinRequestStatus?,
        ): OrganizationResponse =
            OrganizationResponse(
                id = organization.id!!,
                name = organization.name,
                description = organization.description,
                logoUrl = logoUrl,
                // 글과 조직이 아직 연결되지 않아 글 수는 항상 0이다.
                postCount = 0,
                memberCount = memberCount,
                viewerRole = viewerRole,
                followerCount = followerCount,
                isFollowing = isFollowing,
                isAcceptingJoinRequests = organization.isAcceptingJoinRequests,
                viewerJoinRequestStatus = viewerJoinRequestStatus,
            )
    }
}
