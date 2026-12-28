package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.organization.application.ContentPermission
import com.techtaurant.mainserver.post.entity.Post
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
    @field:Schema(description = "게시물 부제 (없으면 null)", nullable = true)
    val subtitle: String?,
    @field:Schema(description = "게시물 내용 일부 (최대 2000자)")
    val content: String,
    @field:Schema(description = "읽는 데 걸리는 시간(분). 전체 본문 500자마다 1분으로 올림하며 빈 본문은 0", example = "7")
    val readingMinutes: Int,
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
    @field:Schema(description = "지정한 대표 이미지나 본문 이미지가 있는지 여부. false면 thumbnailUrl은 기본 이미지이므로 쓰지 않는다")
    val hasThumbnail: Boolean,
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
) {
    companion object {
        private const val POST_LIST_CONTENT_MAX_LENGTH = 2000

        internal fun fromPage(
            page: CursorPageResponse<Post>,
            data: PostListData,
        ): CursorPageResponse<PostListItemResponse> =
            CursorPageResponse(
                content = fromPosts(page.content, data),
                nextCursor = page.nextCursor,
                hasNext = page.hasNext,
                size = page.size,
            )

        internal fun fromPosts(
            posts: List<Post>,
            data: PostListData,
        ): List<PostListItemResponse> = posts.map { from(it, data) }

        private fun from(
            post: Post,
            data: PostListData,
        ): PostListItemResponse {
            val postId = post.id!!
            val authorId = post.author.id!!
            val metadata = data.metadataByPostId.getValue(postId)
            val permission = data.permissionByPostId.getValue(postId)

            return PostListItemResponse(
                id = postId,
                title = post.title,
                subtitle = post.subtitle,
                content = post.content.take(POST_LIST_CONTENT_MAX_LENGTH),
                readingMinutes = post.readingMinutes,
                authorId = authorId,
                authorName = post.author.name,
                authorProfileImageUrl = data.authorProfileImageUrlByUserId[authorId] ?: post.author.getFallbackProfileImageUrl(),
                organization = post.organizationId?.let { data.organizationByOrganizationId[it] },
                coauthors = data.coauthorsByPostId[postId].orEmpty(),
                thumbnailUrl = metadata.thumbnailUrl,
                hasThumbnail = metadata.hasThumbnail,
                category = post.category?.let(CategoryResponse::from),
                isRead = data.viewerStateByPostId[postId]?.isRead ?: false,
                tags = post.tags.map { PostListTagResponse.from(it) },
                viewCount = metadata.viewCount,
                likeCount = metadata.likeCount,
                commentCount = metadata.commentCount,
                seriesCount = data.seriesCountByPostId[postId] ?: 0,
                status = metadata.status,
                canEdit = permission.canEdit,
                canDelete = permission.canDelete,
                createdAt = post.createdAt,
                updatedAt = post.updatedAt,
            )
        }
    }
}

/** 게시물 목록을 위해 일괄 조회한 데이터와 권한을 ID별로 묶습니다. */
internal class PostListData(
    val metadataByPostId: Map<UUID, PostMetadataResponse>,
    val viewerStateByPostId: Map<UUID, PostViewerStateResponse>,
    val permissionByPostId: Map<UUID, ContentPermission>,
    val authorProfileImageUrlByUserId: Map<UUID, String>,
    val organizationByOrganizationId: Map<UUID, PostOrganizationResponse>,
    val coauthorsByPostId: Map<UUID, List<PostCoauthorResponse>>,
    val seriesCountByPostId: Map<UUID, Int>,
)
