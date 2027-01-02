package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.dto.SavePostDraftRequest
import com.techtaurant.mainserver.post.dto.SavedPostDraftResponse
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostDraftSettings
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostDraftSettingsRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PostDraftWriteService(
    private val postRepository: PostRepository,
    private val postDraftSettingsRepository: PostDraftSettingsRepository,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val seriesPostRepository: SeriesPostRepository,
    private val postPermissionPolicy: PostPermissionPolicy,
    private val userRepository: UserRepository,
    private val attachmentService: AttachmentService,
) {
    @Transactional
    fun createDraft(
        userId: UUID,
        request: SavePostDraftRequest,
    ): SavedPostDraftResponse {
        val author = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.ID_NOT_FOUND) }
        val draft =
            Post(
                title = request.title,
                subtitle = normalizeSubtitle(request.subtitle),
                content = request.content,
                author = author,
                status = PostStatusEnum.DRAFT,
            )
        return saveDraft(userId, draft, request)
    }

    @Transactional
    fun replaceDraft(
        postId: UUID,
        request: SavePostDraftRequest,
        userId: UUID,
    ): SavedPostDraftResponse {
        val draft = postRepository.findPostByIdWithAuthorForUpdate(postId)
        if (draft == null || draft.status != PostStatusEnum.DRAFT || draft.author.id != userId) {
            throw ApiException(PostStatus.POST_NOT_FOUND)
        }
        if (!postPermissionPolicy.getPostPermission(draft, userId).canEdit) {
            throw ApiException(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED)
        }

        draft.title = request.title
        draft.subtitle = normalizeSubtitle(request.subtitle)
        draft.content = request.content
        clearPublishLinks(draft)
        return saveDraft(userId, draft, request)
    }

    // 조직과 공동 저자를 비운 글은 조직이나 공동 저자의 시리즈에 담길 수 없으므로, 작성자가 다룰 수 없는 시리즈에서도 뺀다.
    private fun clearPublishLinks(draft: Post) {
        draft.organizationId = null
        draft.category = null
        draft.replaceTags(emptyList())
        postCoauthorRepository.deleteCoauthorsExcept(draft.id!!, emptyList())
        seriesPostRepository.deleteByPostId(draft.id!!)
    }

    private fun normalizeSubtitle(rawSubtitle: String): String? = rawSubtitle.trim().ifEmpty { null }

    private fun saveDraft(
        userId: UUID,
        draft: Post,
        request: SavePostDraftRequest,
    ): SavedPostDraftResponse {
        val postId = postRepository.save(draft).id!!
        postDraftSettingsRepository.save(createSettings(postId, request))

        val contentAttachmentIds = request.attachmentIds.intersect(draft.referencedAttachmentIds().toSet())
        attachmentService.claimTmpAttachments(
            requesterUserId = userId,
            referenceId = postId,
            referenceType = AttachmentReferenceType.POST,
            attachmentIds = (contentAttachmentIds + listOfNotNull(request.thumbnailAttachmentId)).toList(),
        )
        // thumbnail_image는 첨부를 가리키는 외래 키라, 없는 첨부를 먼저 저장하면 404 대신 500이 된다.
        val updatedAt = postRepository.updateThumbnailImage(postId, request.thumbnailAttachmentId)

        return SavedPostDraftResponse(id = postId, updatedAt = updatedAt)
    }

    private fun createSettings(
        postId: UUID,
        request: SavePostDraftRequest,
    ): PostDraftSettings =
        PostDraftSettings(
            postId = postId,
            organizationId = request.organizationId,
            categoryPath = request.categoryPath,
            tagNames = request.tags,
            coauthorIds = request.coauthorIds,
            seriesId = request.seriesId,
            newSeriesTitle = request.normalizedNewSeriesTitle,
            publishStatus = request.publishStatus,
            attachmentIds = request.attachmentIds,
        )
}
