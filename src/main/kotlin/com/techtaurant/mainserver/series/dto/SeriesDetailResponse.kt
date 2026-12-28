package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.post.dto.PostListItemResponse
import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "시리즈 상세")
data class SeriesDetailResponse(
    @field:Schema(description = "시리즈 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "시리즈 이름", example = "Kubernetes 운영 트러블슈팅", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "시리즈 소개 (없으면 null)", requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true)
    val description: String?,
    @field:Schema(
        description = "시리즈를 가진 조직. 개인 시리즈면 null이고, 개인 시리즈의 주인은 만든 사람과 같습니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val organization: PostOrganizationResponse?,
    @field:Schema(description = "만든 사람 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val creatorId: UUID,
    @field:Schema(description = "만든 사람 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    val creatorName: String,
    @field:Schema(description = "만든 사람 프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    val creatorProfileImageUrl: String,
    @field:Schema(description = "현재 사용자가 이름과 소개를 수정할 수 있는지 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    val canEdit: Boolean,
    @field:Schema(description = "현재 사용자가 시리즈를 삭제할 수 있는지 여부 (조직 관리자는 다른 멤버의 시리즈도 삭제 가능)", requiredMode = Schema.RequiredMode.REQUIRED)
    val canDelete: Boolean,
    @field:Schema(
        description = "로그인한 사용자가 이 시리즈에 글을 담고 빼고 순서를 바꿀 수 있는지 여부 (조직 시리즈는 그 조직 멤버, 개인 시리즈는 주인)",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val canEditPosts: Boolean,
    @field:Schema(
        description = "최근 업데이트 시각(UTC). 시리즈 이름·소개를 고친 시각과 보이는 글의 작성 시각 중 가장 늦은 값",
        example = "2026-12-13T00:00:00Z",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val updatedAt: Instant,
    @field:Schema(description = "시리즈 순서대로 정렬한, 보는 사람에게 보이는 글 목록 (공개 글과 본인의 비공개 글)", requiredMode = Schema.RequiredMode.REQUIRED)
    val posts: List<PostListItemResponse>,
    @field:Schema(
        description = "posts와 같은 순서로 나열한 각 글의 현재 rank. 글 순서를 바꿀 때 사이 값을 계산하는 데 씁니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postRanks: List<SeriesPostRankResponse>,
)
