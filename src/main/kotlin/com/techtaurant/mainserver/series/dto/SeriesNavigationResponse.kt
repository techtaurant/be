package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "글이 담긴 시리즈 하나의 모든 글과 지금 글의 위치, 앞뒤 글")
data class SeriesNavigationResponse(
    @field:Schema(description = "시리즈 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "시리즈 이름", example = "Kubernetes 운영 트러블슈팅", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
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
    @field:Schema(description = "보는 사람에게 보이는 글 중 지금 글이 몇 번째인지 (1부터)", example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
    val position: Int,
    @field:Schema(description = "보는 사람에게 보이는 글 수 (공개 글과 본인의 비공개 글)", example = "8", requiredMode = Schema.RequiredMode.REQUIRED)
    val total: Int,
    @field:Schema(description = "보는 사람에게 보이는 모든 글 (시리즈 순서대로, 지금 글 포함). 개수는 total과 같습니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val posts: List<SeriesNavigationPostResponse>,
    @field:Schema(description = "지금 글 바로 앞의 글 최대 2개 (시리즈 순서대로)", requiredMode = Schema.RequiredMode.REQUIRED)
    val previous: List<SeriesNavigationPostResponse>,
    @field:Schema(description = "지금 글 바로 뒤의 글 최대 2개 (시리즈 순서대로)", requiredMode = Schema.RequiredMode.REQUIRED)
    val next: List<SeriesNavigationPostResponse>,
)
