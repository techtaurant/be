package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.dto.SavePostDraftRequest
import com.techtaurant.mainserver.post.dto.SavedPostDraftResponse
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostDraftSettings
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostDraftSettingsRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PostDraftWriteService(
    private val postRepository: PostRepository,
    private val postDraftSettingsRepository: PostDraftSettingsRepository,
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
                subtitle = request.subtitle.trim().ifEmpty { null },
                content = request.content,
                author = author,
                status = PostStatusEnum.DRAFT,
            )
        return saveDraft(draft, request)
    }

    private fun saveDraft(
        draft: Post,
        request: SavePostDraftRequest,
    ): SavedPostDraftResponse {
        val postId = postRepository.save(draft).id!!
        postDraftSettingsRepository.save(createSettings(postId, request))

        val contentAttachmentIds = request.attachmentIds.intersect(draft.referencedAttachmentIds().toSet())
        attachmentService.claimTmpAttachments(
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
            newSeriesTitle = request.newSeriesTitle?.ifBlank { null },
            publishStatus = request.publishStatus,
        )
}
