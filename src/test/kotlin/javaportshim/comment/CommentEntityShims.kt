package com.techtaurant.mainserver.comment.entity

import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun Comment(
    content: String,
    post: Post,
    author: User,
    parent: Comment? = null,
    depth: Int? = null,
    likeCount: Long? = null,
    replyCount: Long? = null,
    children: MutableList<Comment>? = null,
    deletedAt: Instant? = null,
): Comment {
    val builder =
        Comment.builder()
            .content(content)
            .post(post)
            .author(author)
            .parent(parent)
            .deletedAt(deletedAt)
    depth?.let(builder::depth)
    likeCount?.let(builder::likeCount)
    replyCount?.let(builder::replyCount)
    children?.let(builder::children)
    return builder.build()
}

fun CommentLikeLog(
    comment: Comment,
    user: User,
    isLiked: Boolean? = null,
): CommentLikeLog {
    val builder = CommentLikeLog.builder().comment(comment).user(user)
    isLiked?.let(builder::isLiked)
    return builder.build()
}
