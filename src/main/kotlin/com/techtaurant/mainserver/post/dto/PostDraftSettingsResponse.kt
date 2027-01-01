package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostDraftSettings
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "임시 저장 글의 발행 설정")
data class PostDraftSettingsResponse(
    @field:Schema(description = "발행할 조직 ID (내 블로그면 null). 지금은 멤버가 아닌 조직이어도 저장한 값 그대로다", nullable = true)
    val organizationId: UUID?,
    @field:Schema(description = "카테고리 칸에 쓴 글자 그대로 (비었으면 빈 글자)", example = "PostgreSQL/성능/")
    val categoryPath: String,
    @field:Schema(description = "고른 태그 이름. 아직 없는 태그도 쓴 글자 그대로 있다", example = "[\"PostgreSQL\"]")
    val tags: List<String>,
    @field:Schema(description = "공동 저자 목록 (고른 순서, 탈퇴한 사람은 빠짐)")
    val coauthors: List<UserSummaryResponse>,
    @field:Schema(description = "글을 담을 시리즈 ID (없으면 null). 지워진 시리즈여도 저장한 값 그대로다", nullable = true)
    val seriesId: UUID?,
    @field:Schema(description = "앞뒤 공백을 뺀 새 시리즈 이름 (빈 이름은 null)", example = "인덱스 깊이 읽기", nullable = true)
    val newSeriesTitle: String?,
    @field:Schema(
        description = "발행할 때의 공개 범위",
        example = "PUBLISHED",
        implementation = String::class,
        allowableValues = ["PUBLISHED", "PRIVATE"],
    )
    val publishStatus: PostStatusEnum,
) {
    companion object {
        fun from(
            settings: PostDraftSettings,
            coauthors: List<UserSummaryResponse>,
        ): PostDraftSettingsResponse =
            PostDraftSettingsResponse(
                organizationId = settings.organizationId,
                categoryPath = settings.categoryPath,
                tags = settings.tagNames,
                coauthors = coauthors,
                seriesId = settings.seriesId,
                newSeriesTitle = settings.newSeriesTitle,
                publishStatus = settings.publishStatus,
            )

        fun fromLegacyDraft(
            draft: Post,
            coauthors: List<UserSummaryResponse>,
        ): PostDraftSettingsResponse =
            PostDraftSettingsResponse(
                organizationId = draft.organizationId,
                categoryPath = draft.category?.path.orEmpty(),
                tags = draft.tags.map { it.name },
                coauthors = coauthors,
                seriesId = null,
                newSeriesTitle = null,
                publishStatus = PostStatusEnum.PUBLISHED,
            )
    }
}
