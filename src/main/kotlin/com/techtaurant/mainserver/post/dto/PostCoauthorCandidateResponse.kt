package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.enums.PostCoauthorCandidateFollowRelation
import com.techtaurant.mainserver.post.enums.PostCoauthorCandidateState
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "공동 저자 후보 응답")
data class PostCoauthorCandidateResponse(
    @field:Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val userId: UUID,
    @field:Schema(description = "사용자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(
        description = "프로필 이미지 URL. 서비스에 올린 이미지는 URL이 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/users/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val profileImageUrl: String,
    @field:Schema(description = "나와의 팔로우 관계", example = "MUTUAL", requiredMode = Schema.RequiredMode.REQUIRED)
    val followRelation: PostCoauthorCandidateFollowRelation,
    @field:Schema(
        description = "organizationId로 지정한 조직의 멤버인지. organizationId를 보내지 않으면 null",
        example = "true",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val isOrganizationMember: Boolean?,
    @field:Schema(
        description = "공동 저자로 지정할 수 있는지. ADDABLE이 아니면 지정할 수 없는 이유입니다(맞팔로우 아님이 조직 멤버 아님보다 먼저)",
        example = "ADDABLE",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val state: PostCoauthorCandidateState,
)
