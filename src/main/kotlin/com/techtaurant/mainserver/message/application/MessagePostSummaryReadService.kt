package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.message.dto.MessagePostSummaryResponse
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.application.PostThumbnailResolver
import com.techtaurant.mainserver.post.dto.PostForMessageSummary
import com.techtaurant.mainserver.post.entity.calculateReadingMinutes
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessagePostSummaryReadService(
    private val postRepository: PostRepository,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val postThumbnailResolver: PostThumbnailResolver,
    private val userSummaryReadService: UserSummaryReadService,
    private val attachmentService: AttachmentService,
) {
    /** 없는 글은 결과에서 빠진다. 볼 수 있는 글인지는 확인하지 않는다. */
    fun getPostSummaries(postIds: Collection<UUID>): Map<UUID, MessagePostSummaryResponse> {
        if (postIds.isEmpty()) {
            return emptyMap()
        }

        val posts = postRepository.findPostsForMessageSummary(postIds)
        val organizationById = postOrganizationResolver.resolveByOrganizationIds(posts.mapNotNull { it.organizationId }.distinct())
        val coauthorsByPostId = findCoauthors(posts)
        val thumbnailUrlByPostId = findThumbnailUrls(posts)

        return posts.associate { post ->
            post.id to
                MessagePostSummaryResponse(
                    id = post.id,
                    title = post.title,
                    subtitle = post.subtitle,
                    contentPreview = post.contentPreview,
                    thumbnailUrl = thumbnailUrlByPostId[post.id],
                    organization = post.organizationId?.let { organizationById[it] },
                    coauthors = coauthorsByPostId[post.id].orEmpty(),
                    categoryPath = post.categoryPath,
                    readingMinutes = calculateReadingMinutes(post.characterCount),
                )
        }
    }

    private fun findCoauthors(posts: List<PostForMessageSummary>): Map<UUID, List<UserSummaryResponse>> {
        val coauthorIdsByPostId = postCoauthorRepository.findCoauthorIdsByPostIds(posts.map { it.id })
        val coauthorById = userSummaryReadService.getUserSummaries(coauthorIdsByPostId.values.flatten())
        return coauthorIdsByPostId.mapValues { (_, coauthorIds) -> coauthorIds.mapNotNull { coauthorById[it] } }
    }

    private fun findThumbnailUrls(posts: List<PostForMessageSummary>): Map<UUID, String?> {
        val attachmentsByPostId = attachmentService.getConfirmedAttachmentsByReferenceIds(posts.map { it.id }, AttachmentReferenceType.POST)
        val thumbnailByPostId =
            posts.associate { post ->
                val attachments = attachmentsByPostId[post.id].orEmpty()
                post.id to postThumbnailResolver.resolve(post.thumbnailImage, post.referencedAttachmentIds, attachments)
            }
        val urlByAttachmentId = attachmentService.generatePresignedDownloadUrlMapByAttachments(thumbnailByPostId.values.filterNotNull())
        return thumbnailByPostId.mapValues { (_, thumbnail) -> urlByAttachmentId[thumbnail?.id] }
    }
}
