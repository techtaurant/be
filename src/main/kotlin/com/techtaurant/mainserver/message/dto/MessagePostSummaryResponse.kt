package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "메시지가 속한 글의 요약")
data class MessagePostSummaryResponse(
    @field:Schema(description = "글 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "글의 지금 제목", example = "운영 DB 일지 3편", requiredMode = Schema.RequiredMode.REQUIRED)
    val title: String,
    @field:Schema(description = "글의 부제. 없으면 null입니다", requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true)
    val subtitle: String?,
    @field:Schema(description = "본문 앞 300자. Markdown 기호가 그대로 있습니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val contentPreview: String,
    @field:Schema(
        description = "지정한 대표 이미지나 본문에 먼저 나온 이미지의 다운로드 URL. 둘 다 없으면 null이며, URL은 일정 시간이 지나면 만료됩니다",
        example = "https://cdn.example.com/posts/image.png",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val thumbnailUrl: String?,
    @field:Schema(description = "글을 발행한 조직. 개인 글은 null입니다", requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true)
    val organization: PostOrganizationResponse?,
    @field:Schema(description = "지정된 순서의 공동 저자. 없으면 빈 배열입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val coauthors: List<UserSummaryResponse>,
    @field:Schema(
        description = "카테고리 경로. 없으면 null입니다",
        example = "database/postgresql",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val categoryPath: String?,
    @field:Schema(
        description = "읽는 데 걸리는 시간(분). 전체 본문 500자마다 1분으로 올림합니다",
        example = "7",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val readingMinutes: Int,
)
