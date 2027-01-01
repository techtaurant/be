package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.dto.PostDetailAttachmentPresignedUrlResponse
import com.techtaurant.mainserver.post.dto.PostDetailResponse
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.DeletedPostRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 게시물 상세 조회 서비스
 *
 * 게시물 상세 정보를 조회합니다.
 */
@Service
class PostDetailReadService(
    private val postRepository: PostRepository,
    private val postLikeLogRepository: PostLikeLogRepository,
    private val postReadLogRepository: PostReadLogRepository,
    private val attachmentService: AttachmentService,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val postPermissionPolicy: PostPermissionPolicy,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val postCoauthorResolver: PostCoauthorResolver,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val deletedPostRepository: DeletedPostRepository,
    private val postDraftSettingsResolver: PostDraftSettingsResolver,
) {
    /**
     * 게시물 상세 정보를 조회합니다.
     * 조회 로그 기록은 POST /open-api/posts/{postId}/view-logs API가 담당하므로 여기서는 기록하지 않습니다.
     * DRAFT/PRIVATE 상태의 게시물은 작성자, 작성한 에이전트의 운영자, 공동 저자만 조회할 수 있습니다.
     *
     * @param postId 게시물 ID
     * @param userId 조회한 사용자 ID (비회원인 경우 null)
     * @return 게시물 상세 응답 DTO
     * @throws ApiException 게시물이 존재하지 않거나 권한이 없는 경우 POST_NOT_FOUND, 공개된 채로 지운 게시물이면 POST_DELETED
     */
    @Transactional(readOnly = true)
    fun getPostDetail(
        postId: UUID,
        userId: UUID?,
    ): PostDetailResponse {
        val post = getAccessiblePostDetailById(postId, userId)

        return toPostDetailResponse(post, userId)
    }

    /**
     * 로그인한 사용자가 직접 작성했거나 운영하는 에이전트가 작성한 글, 공동 저자로 참여한 글의 상세 정보를 조회합니다.
     *
     * 공개 캐시 경로와 분리된 인증 전용 조회이며, 작성자 미리보기 성격이므로 조회 로그를 기록하지 않습니다.
     */
    @Transactional(readOnly = true)
    fun getMyPostDetail(
        postId: UUID,
        userId: UUID,
    ): PostDetailResponse {
        val post = getAccessiblePostDetailById(postId, userId)

        if (!isWriter(post, userId)) {
            throw ApiException(PostStatus.POST_NOT_FOUND)
        }

        return toPostDetailResponse(post, userId)
    }

    @Transactional(readOnly = true)
    fun getAccessiblePostDetailById(
        postId: UUID,
        userId: UUID?,
    ): Post {
        val post =
            postRepository.findPostDetailByIdForViewer(postId, userId)
                ?: throw ApiException(resolveMissingPostStatus(postId))

        if (post.status != PostStatusEnum.PUBLISHED) {
            if (userId == null || !isWriter(post, userId)) {
                throw ApiException(PostStatus.POST_NOT_FOUND)
            }
        }

        return post
    }

    private fun resolveMissingPostStatus(postId: UUID): PostStatus =
        if (deletedPostRepository.existsByPostId(postId)) PostStatus.POST_DELETED else PostStatus.POST_NOT_FOUND

    // 공동 저자는 글을 고칠 수 있으므로 비공개·임시 저장 글도 작성자처럼 읽을 수 있어야 한다.
    fun isWriter(
        post: Post,
        userId: UUID,
    ): Boolean =
        post.author.id == userId ||
            post.author.operatorUserId == userId ||
            userId in postCoauthorRepository.findCoauthorIdsByPostId(post.id!!)

    private fun toPostDetailResponse(
        post: Post,
        userId: UUID?,
    ): PostDetailResponse {
        val postId = post.id!!
        val likeStatus = resolveLikeStatus(postId, userId)
        val isRead = resolveReadStatus(postId, userId)
        val attachmentPresignedUrls = getAttachmentPresignedUrls(postId)
        val authorProfileImageUrl = userProfileImageResolver.resolve(post.author)
        val permission = postPermissionPolicy.getPostPermission(post, userId)
        val organization = post.organizationId?.let { postOrganizationResolver.resolve(listOf(post))[it] }
        val isDraftOpenedByAuthor = post.status == PostStatusEnum.DRAFT && post.author.id == userId
        val draft = if (isDraftOpenedByAuthor) postDraftSettingsResolver.resolve(post) else null
        val coauthors = draft?.linkedCoauthors ?: postCoauthorResolver.resolve(listOf(post))[postId].orEmpty()

        return PostDetailResponse.from(
            post = post,
            likeStatus = likeStatus,
            isRead = isRead,
            canEdit = permission.canEdit,
            canDelete = permission.canDelete,
            authorProfileImageUrl = authorProfileImageUrl,
            organization = organization,
            coauthors = coauthors,
            draftSettings = draft?.settings,
            attachmentPresignedUrls = attachmentPresignedUrls,
        )
    }

    private fun resolveLikeStatus(
        postId: UUID,
        userId: UUID?,
    ): LikeStatus {
        val log = userId?.let { postLikeLogRepository.findByPostIdAndUserId(postId, it) }

        return when {
            log == null -> LikeStatus.NONE
            log.isLiked -> LikeStatus.LIKE
            else -> LikeStatus.DISLIKE
        }
    }

    private fun resolveReadStatus(
        postId: UUID,
        userId: UUID?,
    ): Boolean {
        return userId?.let { postReadLogRepository.existsByPostIdAndUserId(postId, it) } ?: false
    }

    private fun getAttachmentPresignedUrls(postId: UUID): List<PostDetailAttachmentPresignedUrlResponse> {
        return attachmentService.generatePresignedDownloadUrlMapByReference(postId, AttachmentReferenceType.POST)
            .map { (attachmentId, presignedUrl) ->
                PostDetailAttachmentPresignedUrlResponse.from(attachmentId, presignedUrl)
            }
    }
}
