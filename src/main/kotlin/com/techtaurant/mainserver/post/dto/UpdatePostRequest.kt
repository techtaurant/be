package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.series.dto.SeriesTitleLength
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.util.UUID

/**
 * 게시물 수정 요청 DTO
 *
 * 모든 필드가 선택적이며, 포함된 필드만 업데이트됩니다.
 * 상태 전환 시 DRAFT를 제외한 상태는 제목과 본문이 필수입니다.
 *
 * @property title 게시물 제목 (선택, 최대 200자)
 * @property subtitle 게시물 부제 (선택, 최대 200자, 생략 시 유지, 빈 문자열이나 공백뿐이면 지움)
 * @property content 게시물 본문 (선택, 변경 시 본문에서 참조가 사라진 기존 첨부 제거)
 * @property categoryPath 카테고리 경로 (선택)
 * @property tags 태그 목록 (선택)
 * @property attachmentIds 새로 확정할 첨부 ID 목록 (유지·삭제 판단은 항상 본문 참조 기준)
 * @property thumbnailAttachmentId 대표 썸네일 첨부 ID (생략 시 유지, 지정된 적 없으면 본문 첫 첨부로 노출, 교체 시 본문에서 참조되지 않는 이전 썸네일은 삭제)
 * @property status 게시물 상태 (선택, DRAFT/PUBLISHED/PRIVATE)
 * @property coauthorIds 공동 저자 사용자 ID 목록 (선택, 생략 시 유지, 보내면 이 목록으로 교체하고 빈 목록이면 모두 해제, 작성자만 바꿀 수 있음)
 * @property seriesIds 글을 담을 시리즈 ID 목록 (선택, 생략 시 유지, 보내면 새 시리즈 맨 뒤에 담고 빠진 시리즈에서 뺌, 요청한 사람이 다룰 수 없는 시리즈는 유지)
 * @property newSeriesTitle 새로 만들어 글을 담을 시리즈 이름 (선택, 앞뒤 공백을 뺀 1~40자, 발행한 글만 담을 수 있음)
 * @property organizationId 임시 저장 글을 발행할 조직 ID (선택, 그 조직 멤버만 지정 가능, 생략 시 유지, 발행한 글의 조직은 바꿀 수 없음)
 */
@Schema(description = "게시물 수정 요청")
data class UpdatePostRequest(
    @field:Size(max = 200, message = "제목은 최대 200자까지 가능합니다")
    @field:Schema(description = "게시물 제목", example = "Spring Boot 시작하기", maxLength = 200)
    val title: String? = null,
    @field:Size(max = 200, message = "부제는 최대 200자까지 가능합니다")
    @field:Schema(
        description = "게시물 부제 (생략 시 유지, 앞뒤 공백을 빼고 저장하며, 빈 문자열이나 공백뿐이면 지움)",
        example = "io_method 하나 바꿨을 뿐인데 읽기가 빨라졌다",
        maxLength = 200,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val subtitle: String? = null,
    @field:Schema(description = "게시물 본문 (변경 시 본문에서 참조가 사라진 기존 첨부 제거)", example = "Spring Boot를 사용하면...")
    val content: String? = null,
    @field:Schema(description = "카테고리 경로 (슬래시로 구분, 최대 5단계)", example = "java/spring/deepdive")
    val categoryPath: String? = null,
    @field:ArraySchema(
        schema = Schema(description = "태그명", example = "spring"),
        arraySchema = Schema(description = "태그 목록 (대소문자, 앞의 #, 앞뒤 공백만 다른 이름은 하나로 세어 최대 10개)"),
    )
    val tags: List<String>? = null,
    @field:Schema(
        description =
            "새로 확정할 attachment ID 목록 (본문에 참조가 있는 항목만 확정되며, 첨부 유지·삭제는 목록과 무관하게 본문 참조 기준으로 판단. " +
                "임시 저장 글을 발행할 때 생략하면 마지막으로 저장한 목록을 사용하고, 빈 목록을 보내면 본문 이미지를 확정하지 않음)",
        example = "[\"01234567-89ab-cdef-0123-456789abcdef\"]",
    )
    val attachmentIds: List<UUID>? = null,
    @field:Schema(
        description =
            "대표 썸네일로 사용할 attachment ID " +
                "(생략 시 기존 썸네일 유지, 지정된 적 없으면 본문 첫 첨부로 노출, " +
                "교체 시 본문에서 참조되지 않는 이전 썸네일은 삭제. " +
                "DRAFT도 저장되며, 이때 첨부는 확정되지 않고 tmp 경로에 남으며 이전 썸네일도 삭제하지 않는다)",
        example = "01234567-89ab-cdef-0123-456789abcdef",
    )
    val thumbnailAttachmentId: UUID? = null,
    @field:Schema(description = "게시물 상태 (DRAFT/PUBLISHED/PRIVATE). DRAFT는 임시 저장 글에만 보낼 수 있음", example = "PUBLISHED")
    val status: PostStatusEnum? = null,
    @field:Size(max = Post.MAX_COAUTHOR_COUNT, message = "공동 저자는 최대 10명까지 지정할 수 있습니다")
    @field:ArraySchema(
        maxItems = Post.MAX_COAUTHOR_COUNT,
        schema = Schema(description = "공동 저자 사용자 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema =
            Schema(
                description =
                    "공동 저자 사용자 ID 목록 (생략 시 유지, 보내면 이 목록으로 교체하고 빈 목록이면 모두 해제, 최대 10명, 작성자만 바꿀 수 있음. " +
                        "새로 더하는 사용자는 작성자와 서로 팔로우해야 하고 조직 글이면 그 조직 멤버여야 함)",
            ),
    )
    val coauthorIds: List<UUID>? = null,
    @field:Size(max = 100, message = "시리즈는 최대 100개까지 지정할 수 있습니다")
    @field:ArraySchema(
        maxItems = 100,
        schema = Schema(description = "시리즈 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema =
            Schema(
                description =
                    "글을 담을 시리즈 ID 목록 (생략 시 유지, 최대 100개. 보내면 새로 고른 시리즈 맨 뒤에 담고 목록에서 빠진 시리즈에서 빼며, 빈 목록이면 모두 뺌. " +
                        "요청한 사람이 글을 담고 뺄 수 없는 시리즈(공동 저자의 개인 시리즈 등)는 목록에 없어도 그대로 둠. 새로 담는 규칙은 시리즈 글 추가 API와 같음)",
            ),
    )
    val seriesIds: List<UUID>? = null,
    @field:SeriesTitleLength
    @field:Schema(
        description =
            "새로 만들어 글을 첫 회차로 담을 시리즈 이름 (앞뒤 공백을 뺀 1~40자. 조직 글이면 그 조직의 시리즈, 개인 글이면 요청한 사람의 시리즈가 됨. " +
                "seriesIds를 생략하면 담긴 시리즈는 그대로 두고, 함께 보내면 그 목록에 맞춘 뒤 새 시리즈에도 담음. 발행(PUBLISHED)하지 않은 글에 보내면 거절함)",
        example = "인덱스 깊이 읽기",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val newSeriesTitle: String? = null,
    @field:Schema(
        description =
            "발행할 조직 ID (임시 저장 글을 발행할 때만 쓰며, 임시 저장 상태로 두는 요청에서는 무시함. 그 조직 멤버만 지정할 수 있음. 생략하면 글의 조직을 유지함. " +
                "발행한 글에 지금과 다른 값을 보내면 거절함)",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val organizationId: UUID? = null,
)
