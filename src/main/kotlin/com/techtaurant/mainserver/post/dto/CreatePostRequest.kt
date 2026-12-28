package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.TaggedContent
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.series.dto.SeriesTitleLength
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

/**
 * 게시물 생성 요청 DTO
 *
 * @property title 게시물 제목 (DRAFT는 선택, 나머지는 필수)
 * @property subtitle 게시물 부제 (선택, 최대 200자, 앞뒤 공백을 빼고 저장하며 공백뿐이면 부제 없음)
 * @property content 게시물 본문 (DRAFT는 선택, 나머지는 필수)
 * @property categoryPath 카테고리 경로 (선택, 예: "java/spring/deepdive")
 * @property tags 태그 목록 (선택, 여러 개 가능)
 * @property status 게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개, 기본값: PUBLISHED)
 * @property createdAt 게시물 생성일시 (선택, 입력하지 않으면 서버 시간이 사용됨)
 * @property organizationId 발행 대상 조직 ID (선택, 입력하지 않으면 개인 글, 그 조직 멤버만 지정 가능)
 * @property coauthorIds 공동 저자 사용자 ID 목록 (선택, 최대 10명, 작성자와 서로 팔로우하는 사용자만, 조직 글이면 그 조직 멤버만)
 * @property seriesIds 글을 담을 시리즈 ID 목록 (선택, 각 시리즈 맨 뒤에 담음, 발행한 글만 담을 수 있음)
 * @property newSeriesTitle 새로 만들어 글을 담을 시리즈 이름 (선택, 앞뒤 공백을 뺀 1~40자, 발행한 글만 담을 수 있음)
 */
@Schema(description = "게시물 생성 요청")
data class CreatePostRequest(
    @field:Size(max = 200, message = "제목은 최대 200자까지 가능합니다")
    @field:Schema(description = "게시물 제목 (DRAFT는 선택, 나머지는 필수)", example = "Spring Boot 시작하기", maxLength = 200)
    val title: String? = null,
    @field:Size(max = 200, message = "부제는 최대 200자까지 가능합니다")
    @field:Schema(
        description = "게시물 부제 (앞뒤 공백을 빼고 저장하며, 보내지 않거나 공백뿐이면 부제 없음)",
        example = "io_method 하나 바꿨을 뿐인데 읽기가 빨라졌다",
        maxLength = 200,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val subtitle: String? = null,
    @field:Schema(description = "게시물 본문 (DRAFT는 선택, 나머지는 필수)", example = "Spring Boot를 사용하면...")
    val content: String? = null,
    @field:Schema(description = "카테고리 경로 (슬래시로 구분, 최대 5단계)", example = "java/spring/deepdive")
    val categoryPath: String? = null,
    @field:Size(max = TaggedContent.MAX_TAG_COUNT, message = "태그는 최대 10개까지 설정할 수 있습니다")
    @field:ArraySchema(maxItems = TaggedContent.MAX_TAG_COUNT, schema = Schema(description = "태그명", example = "spring"))
    val tags: List<String>? = null,
    @field:Schema(description = "게시물에 연결할 attachment ID 목록", example = "[\"01234567-89ab-cdef-0123-456789abcdef\"]")
    val attachmentIds: List<UUID>? = null,
    @field:Schema(
        description = "대표 썸네일로 사용할 attachment ID (DRAFT도 저장되며, 이때 첨부는 확정되지 않고 tmp 경로에 남는다)",
        example = "01234567-89ab-cdef-0123-456789abcdef",
    )
    val thumbnailAttachmentId: UUID? = null,
    @field:Schema(description = "게시물 상태 (DRAFT/PUBLISHED/PRIVATE, 기본값: PUBLISHED)", example = "PUBLISHED")
    val status: PostStatusEnum? = null,
    @field:Schema(description = "게시물 생성일시 (ISO-8601 UTC, 입력하지 않으면 서버 시간이 사용됨)", example = "2026-04-25T10:15:30Z")
    val createdAt: Instant? = null,
    @field:Schema(
        description = "발행 대상 조직 ID (입력하지 않으면 개인 글, 그 조직 멤버만 지정할 수 있고 카테고리는 조직 카테고리에서 찾거나 만든다)",
        example = "01234567-89ab-cdef-0123-456789abcdef",
    )
    val organizationId: UUID? = null,
    @field:Size(max = Post.MAX_COAUTHOR_COUNT, message = "공동 저자는 최대 10명까지 지정할 수 있습니다")
    @field:ArraySchema(
        maxItems = Post.MAX_COAUTHOR_COUNT,
        schema = Schema(description = "공동 저자 사용자 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema = Schema(description = "공동 저자 사용자 ID 목록 (최대 10명, 작성자 본인 제외, 작성자와 서로 팔로우하는 사용자만, 조직 글이면 그 조직 멤버만)"),
    )
    val coauthorIds: List<UUID>? = null,
    @field:Size(max = 100, message = "시리즈는 최대 100개까지 지정할 수 있습니다")
    @field:ArraySchema(
        maxItems = 100,
        schema = Schema(description = "시리즈 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema =
            Schema(
                description =
                    "글을 담을 시리즈 ID 목록 (최대 100개, 각 시리즈 맨 뒤에 담음. 시리즈 글 추가 API와 같은 규칙으로 발행(PUBLISHED)한 글만 담을 수 있어 " +
                        "임시저장·비공개 글에 보내면 거절하며, 조직 시리즈는 그 조직 글만, 개인 시리즈는 주인이 쓰거나 공동 저자인 개인 글만 담음)",
            ),
    )
    val seriesIds: List<UUID>? = null,
    @field:SeriesTitleLength
    @field:Schema(
        description =
            "새로 만들어 글을 첫 회차로 담을 시리즈 이름 (앞뒤 공백을 뺀 1~40자. 조직 글이면 그 조직의 시리즈, 개인 글이면 요청한 사람의 시리즈가 되고, " +
                "seriesIds와 함께 보내면 둘 다 담음. 발행(PUBLISHED)하지 않는 글에 보내면 거절함)",
        example = "인덱스 깊이 읽기",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val newSeriesTitle: String? = null,
)
