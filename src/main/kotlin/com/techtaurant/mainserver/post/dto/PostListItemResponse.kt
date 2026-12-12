package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.post.enums.PostStatusEnum
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "게시물 목록 아이템")
data class PostListItemResponse(
    @field:Schema(description = "게시물 ID")
    val id: UUID,
    @field:Schema(description = "게시물 제목")
    val title: String,
    @field:Schema(description = "게시물 내용 일부 (최대 2000자)")
    val content: String,
    @field:Schema(description = "작성자 ID")
    val authorId: UUID,
    @field:Schema(description = "작성자 이름")
    val authorName: String,
    @field:Schema(description = "작성자 프로필 이미지 URL")
    val authorProfileImageUrl: String,
    @field:Schema(description = "게시물이 발행된 조직 (개인 글이면 null)", nullable = true)
    val organization: PostOrganizationResponse?,
    @field:Schema(description = "공동 저자 목록 (지정된 순서, 없으면 빈 배열)")
    val coauthors: List<PostCoauthorResponse>,
    @field:Schema(description = "게시물 썸네일 이미지 URL")
    val thumbnailUrl: String,
    @field:Schema(description = "게시물 카테고리")
    val category: CategoryResponse?,
    @field:Schema(description = "로그인한 사용자가 읽은 게시물인지 여부")
    val isRead: Boolean,
    @field:Schema(description = "태그 목록")
    val tags: List<PostListTagResponse>,
    @field:Schema(description = "조회수")
    val viewCount: Long,
    @field:Schema(description = "좋아요수")
    val likeCount: Long,
    @field:Schema(description = "댓글수")
    val commentCount: Long,
    @field:Schema(description = "이 게시물이 담긴 시리즈 수")
    val seriesCount: Int,
    @field:Schema(description = "게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개)")
    val status: PostStatusEnum,
    @field:Schema(description = "로그인한 사용자가 이 게시물을 수정할 수 있는지 여부 (비회원은 항상 false)")
    val canEdit: Boolean,
    @field:Schema(description = "로그인한 사용자가 이 게시물을 삭제할 수 있는지 여부 (조직 관리자는 다른 멤버의 조직 글도 true, 비회원은 항상 false)")
    val canDelete: Boolean,
    @field:Schema(description = "작성일")
    val createdAt: Instant,
    @field:Schema(description = "최종 수정일")
    val updatedAt: Instant,
)
