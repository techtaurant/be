package com.techtaurant.mainserver.post.entity

import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.user.entity.User
import java.time.LocalDate
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun Post(
    title: String,
    content: String,
    author: User,
    category: Category? = null,
    tags: MutableSet<Tag>? = null,
    viewCount: Long? = null,
    likeCount: Long? = null,
    commentCount: Long? = null,
    thumbnailImage: UUID? = null,
    status: PostStatusEnum? = null,
): Post {
    val builder =
        Post.builder()
            .title(title)
            .content(content)
            .author(author)
            .category(category)
            .thumbnailImage(thumbnailImage)
    tags?.let(builder::tags)
    viewCount?.let(builder::viewCount)
    likeCount?.let(builder::likeCount)
    commentCount?.let(builder::commentCount)
    status?.let(builder::status)
    return builder.build()
}

fun Tag(name: String): Tag = Tag.builder().name(name).build()

fun Category(
    user: User,
    name: String,
    path: String,
    depth: Int,
    parent: Category? = null,
    children: MutableList<Category>? = null,
): Category {
    val builder =
        Category.builder()
            .user(user)
            .name(name)
            .path(path)
            .depth(depth)
            .parent(parent)
    children?.let(builder::children)
    return builder.build()
}

fun PostReadLog(
    postId: UUID,
    user: User,
): PostReadLog = PostReadLog.builder().postId(postId).user(user).build()

fun PostLikeLog(
    post: Post,
    user: User,
    isLiked: Boolean? = null,
): PostLikeLog {
    val builder = PostLikeLog.builder().post(post).user(user)
    isLiked?.let(builder::isLiked)
    return builder.build()
}

fun PostDailyStats(
    post: Post,
    statDate: LocalDate,
    viewCount: Long? = null,
    likeCount: Long? = null,
    commentCount: Long? = null,
): PostDailyStats {
    val builder = PostDailyStats.builder().post(post).statDate(statDate)
    viewCount?.let(builder::viewCount)
    likeCount?.let(builder::likeCount)
    commentCount?.let(builder::commentCount)
    return builder.build()
}
