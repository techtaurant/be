package com.techtaurant.mainserver.comment.dto

import com.techtaurant.mainserver.comment.enums.CommentSortType
import com.techtaurant.mainserver.common.enums.LikeStatus
import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun CreateCommentRequest(
    content: String,
    postId: UUID,
    parentId: UUID? = null,
): CreateCommentRequest =
    CreateCommentRequest.builder()
        .content(content)
        .postId(postId)
        .parentId(parentId)
        .build()

fun RecordCommentLikeRequest(likeStatus: LikeStatus): RecordCommentLikeRequest =
    RecordCommentLikeRequest.builder().likeStatus(likeStatus).build()

fun CommentCursor(
    sortValue: Long,
    createdAt: Instant,
    id: UUID,
    sortType: CommentSortType,
): CommentCursor =
    CommentCursor.builder()
        .sortValue(sortValue)
        .createdAt(createdAt)
        .id(id)
        .sortType(sortType)
        .build()

fun CommentCursor.copy(
    sortValue: Long = this.sortValue,
    createdAt: Instant = this.createdAt,
    id: UUID = this.id,
    sortType: CommentSortType = this.sortType,
): CommentCursor =
    toBuilder()
        .sortValue(sortValue)
        .createdAt(createdAt)
        .id(id)
        .sortType(sortType)
        .build()
