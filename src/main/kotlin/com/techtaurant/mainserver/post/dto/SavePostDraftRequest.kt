package com.techtaurant.mainserver.post.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.TaggedContent
import com.techtaurant.mainserver.post.entity.isTagNameTooLong
import com.techtaurant.mainserver.post.entity.normalizeTagName
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.series.entity.Series
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Size
import java.util.UUID

@Schema(description = "임시 저장 요청. 보내지 않은 칸은 비운 값으로 저장한다")
data class SavePostDraftRequest(
    @field:Size(max = 200, message = "제목은 최대 200자까지 가능합니다")
    @field:Schema(description = "게시물 제목", example = "인덱스는 왜 느려질까", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val title: String = "",
    @field:Size(max = 200, message = "부제는 최대 200자까지 가능합니다")
    @field:Schema(description = "게시물 부제", example = "B-Tree를 직접 따라가 봤다", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val subtitle: String = "",
    @field:Schema(description = "게시물 본문", example = "인덱스를 하나 더했더니...", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val content: String = "",
    @field:Schema(description = "발행할 조직 ID (null이면 내 블로그, 멤버인지는 발행할 때 검사)")
    val organizationId: UUID? = null,
    @field:Size(max = 500, message = "카테고리 경로는 최대 500자까지 가능합니다")
    @field:Schema(description = "카테고리 칸에 쓴 글자 그대로", example = "PostgreSQL/성능/", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val categoryPath: String = "",
    @field:JsonSetter(contentNulls = Nulls.FAIL)
    @field:Size(max = TaggedContent.MAX_TAG_COUNT, message = "태그는 최대 10개까지 설정할 수 있습니다")
    @field:Schema(
        description = "고른 태그 이름. 쓴 글자 그대로 저장하고 태그를 만들지 않는다",
        example = "[\"PostgreSQL\"]",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val tags: List<String> = emptyList(),
    @field:JsonSetter(contentNulls = Nulls.FAIL)
    @field:Size(max = Post.MAX_COAUTHOR_COUNT, message = "공동 저자는 최대 10명까지 지정할 수 있습니다")
    @field:Schema(description = "공동 저자 사용자 ID 목록 (자격은 발행할 때 검사)", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    val coauthorIds: List<UUID> = emptyList(),
    @field:Schema(description = "글을 담을 시리즈 ID (newSeriesTitle과 함께 보낼 수 없음)")
    val seriesId: UUID? = null,
    @field:Schema(description = "발행할 때 새로 만들 시리즈 이름 (앞뒤 공백을 뺀 최대 40자, 빈 이름은 null, seriesId와 함께 보낼 수 없음)", example = "인덱스 깊이 읽기")
    val newSeriesTitle: String? = null,
    @field:Schema(
        description = "발행할 때의 공개 범위",
        example = "PUBLISHED",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        implementation = String::class,
        allowableValues = ["PUBLISHED", "PRIVATE"],
    )
    val publishStatus: PostStatusEnum = PostStatusEnum.PUBLISHED,
    @field:JsonSetter(contentNulls = Nulls.FAIL)
    @field:Schema(
        description = "본문에 지금 보이는 이미지의 attachment ID 전체 목록. 발행 요청에서 attachmentIds를 생략하면 마지막으로 저장한 목록을 사용한다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val attachmentIds: List<UUID> = emptyList(),
    @field:Schema(description = "대표 이미지로 쓸 attachment ID")
    val thumbnailAttachmentId: UUID? = null,
) {
    @get:JsonIgnore
    @get:AssertTrue(message = "태그 이름은 최대 50자까지 가능합니다")
    @get:Schema(hidden = true)
    val isTagNameLengthValid: Boolean
        get() = tags.none { isTagNameTooLong(normalizeTagName(it)) }

    @get:JsonIgnore
    @get:Schema(hidden = true)
    val normalizedNewSeriesTitle: String? = newSeriesTitle?.trim()?.ifEmpty { null }

    // `@Size`는 이모지를 두 자로 센다.
    @get:JsonIgnore
    @get:AssertTrue(message = "시리즈 이름은 최대 40자까지 가능합니다")
    @get:Schema(hidden = true)
    val isNewSeriesTitleLengthValid: Boolean
        get() {
            val seriesTitle = normalizedNewSeriesTitle ?: return true
            return seriesTitle.codePointCount(0, seriesTitle.length) <= Series.MAX_TITLE_LENGTH
        }

    @get:JsonIgnore
    @get:AssertTrue(message = "seriesId와 newSeriesTitle은 함께 보낼 수 없습니다")
    @get:Schema(hidden = true)
    val isSeriesSelectionValid: Boolean
        get() = seriesId == null || normalizedNewSeriesTitle == null

    @get:JsonIgnore
    @get:AssertTrue(message = "publishStatus는 PUBLISHED 또는 PRIVATE이어야 합니다")
    @get:Schema(hidden = true)
    val isPublishStatusValid: Boolean
        get() = publishStatus != PostStatusEnum.DRAFT
}
