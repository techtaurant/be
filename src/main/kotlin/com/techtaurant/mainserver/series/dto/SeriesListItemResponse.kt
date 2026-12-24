package com.techtaurant.mainserver.series.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "시리즈 목록 아이템")
data class SeriesListItemResponse(
    @field:Schema(description = "시리즈 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "시리즈 이름", example = "JVM 혼자 공부하기", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "시리즈 소개 (없으면 null)", requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true)
    val description: String?,
    @field:Schema(description = "보는 사람에게 보이는 글 수 (공개 글과 본인의 비공개 글)", example = "6", requiredMode = Schema.RequiredMode.REQUIRED)
    val postCount: Int,
    @field:Schema(
        description = "표지 이미지 URL. 보이는 글 중 앞 순서부터 썸네일이 있는 글을 최대 3개 고르며, 기본 썸네일은 넣지 않습니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val coverImageUrls: List<String>,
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
        description = "최근 업데이트 시각(UTC). 시리즈 이름·소개를 고친 시각과 보이는 글의 작성 시각 중 가장 늦은 값",
        example = "2026-12-13T00:00:00Z",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val updatedAt: Instant,
)
