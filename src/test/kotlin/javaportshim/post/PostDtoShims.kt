package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun CreatePostRequest(
    title: String? = null,
    content: String? = null,
    categoryPath: String? = null,
    tags: List<String>? = null,
    attachmentIds: List<UUID>? = null,
    thumbnailAttachmentId: UUID? = null,
    status: PostStatusEnum? = null,
    createdAt: Instant? = null,
): CreatePostRequest =
    CreatePostRequest.builder()
        .title(title)
        .content(content)
        .categoryPath(categoryPath)
        .tags(tags)
        .attachmentIds(attachmentIds)
        .thumbnailAttachmentId(thumbnailAttachmentId)
        .status(status)
        .createdAt(createdAt)
        .build()

fun UpdatePostRequest(
    title: String? = null,
    content: String? = null,
    categoryPath: String? = null,
    tags: List<String>? = null,
    attachmentIds: List<UUID>? = null,
    thumbnailAttachmentId: UUID? = null,
    status: PostStatusEnum? = null,
): UpdatePostRequest =
    UpdatePostRequest.builder()
        .title(title)
        .content(content)
        .categoryPath(categoryPath)
        .tags(tags)
        .attachmentIds(attachmentIds)
        .thumbnailAttachmentId(thumbnailAttachmentId)
        .status(status)
        .build()

fun PostForSitemap(
    id: UUID,
    updatedAt: Instant,
): PostForSitemap = PostForSitemap.builder().id(id).updatedAt(updatedAt).build()

fun RecordPostReadRequest(isRead: Boolean): RecordPostReadRequest = RecordPostReadRequest.builder().isRead(isRead).build()

fun RecordPostLikeRequest(likeStatus: LikeStatus): RecordPostLikeRequest = RecordPostLikeRequest.builder().likeStatus(likeStatus).build()

fun PostCursor(
    sortValue: Long,
    createdAt: Instant,
    id: UUID,
    sortType: PostSortType,
): PostCursor =
    PostCursor.builder()
        .sortValue(sortValue)
        .createdAt(createdAt)
        .id(id)
        .sortType(sortType)
        .build()

fun PostCursor.copy(
    sortValue: Long = this.sortValue,
    createdAt: Instant = this.createdAt,
    id: UUID = this.id,
    sortType: PostSortType = this.sortType,
): PostCursor =
    toBuilder()
        .sortValue(sortValue)
        .createdAt(createdAt)
        .id(id)
        .sortType(sortType)
        .build()
