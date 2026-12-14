package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.post.application.PostThumbnailResolver
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.entity.User
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.util.UUID

// 알림 썸네일에 쓸 행위자 프로필 이미지와 게시글 썸네일의 URL을 해석하고, 이미지가 없으면 기본 이미지의 절대 URL로 채운다.
@Component
class NotificationImageUrlResolver(
    private val attachmentService: AttachmentService,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val postThumbnailResolver: PostThumbnailResolver,
    @param:Value("\${app.default-post-thumbnail-url}")
    private val defaultPostThumbnailUrl: String,
    @param:Value("\${app.default-user-thumbnail-url:/static/images/user-thumbnail.png}")
    private val defaultUserThumbnailUrl: String,
    @param:Value("\${swagger.base-url}")
    private val baseUrl: String,
) {
    fun resolveActorProfileImageUrlByUserId(usersById: Map<UUID, User>): Map<UUID, String> {
        if (usersById.isEmpty()) {
            return emptyMap()
        }

        return userProfileImageResolver.resolve(usersById.values.toList())
    }

    fun resolveActorProfileImageUrl(
        actor: User?,
        actorProfileImageUrlByUserId: Map<UUID, String>,
    ): String {
        val resolvedImageUrl = actor?.id?.let(actorProfileImageUrlByUserId::get)
        return absoluteUrl(resolvedImageUrl).ifBlank { defaultUserThumbnailUrl() }
    }

    fun resolvePostThumbnailUrlByPostId(postsById: Map<UUID, Post>): Map<UUID, String> {
        if (postsById.isEmpty()) {
            return emptyMap()
        }

        val postIds = postsById.keys.toList()
        val attachmentsByPostId =
            attachmentService.getConfirmedAttachmentsByReferenceIds(postIds, AttachmentReferenceType.POST)
        val thumbnailAttachmentByPostId =
            postsById.values.associate { post ->
                val postId = post.id!!
                val attachments = attachmentsByPostId[postId].orEmpty()

                postId to postThumbnailResolver.resolve(post, attachments)
            }
        val presignedThumbnailUrlByAttachmentId =
            thumbnailAttachmentByPostId.values
                .filterNotNull()
                .takeIf { it.isNotEmpty() }
                ?.let { attachmentService.generatePresignedDownloadUrlMapByAttachments(it) }
                ?: emptyMap()

        return postsById.values.associate { post ->
            val postId = post.id!!
            val thumbnailUrl =
                thumbnailAttachmentByPostId[postId]
                    ?.id
                    ?.let { attachmentId -> presignedThumbnailUrlByAttachmentId[attachmentId] }
                    ?: defaultPostThumbnailUrl()
            postId to thumbnailUrl
        }
    }

    fun defaultPostThumbnailUrl(): String = absoluteUrl(defaultPostThumbnailUrl)

    private fun defaultUserThumbnailUrl(): String = absoluteUrl(defaultUserThumbnailUrl)

    private fun absoluteUrl(url: String?): String {
        val candidate = url?.trim().orEmpty()
        if (candidate.isBlank()) {
            return candidate
        }

        return when {
            candidate.startsWith("http://") -> candidate
            candidate.startsWith("https://") -> candidate
            candidate.startsWith("/") -> "${baseUrl.trimEnd('/')}$candidate"
            else -> candidate
        }
    }
}
