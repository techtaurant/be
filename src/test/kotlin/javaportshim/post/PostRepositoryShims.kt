package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.application.PostWithSortValue
import com.techtaurant.mainserver.post.dto.PostCursor
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

// Kotlin 선언에 있던 기본값이다. main은 인자를 모두 주어 부르므로 Java에는 오버로드가 없고, 생략 모양은 테스트만 쓴다.
fun PostRepositoryCustom.findPostsWithConditions(
    cursor: PostCursor?,
    size: Int,
    period: PostPeriod,
    sortType: PostSortType,
    authorId: UUID? = null,
    statuses: List<PostStatusEnum>? = null,
    categoryId: UUID? = null,
    visibleToUserId: UUID? = null,
    tagIds: List<UUID>? = null,
    viewerId: UUID? = null,
    keyword: String? = null,
): List<PostWithSortValue> =
    this.findPostsWithConditions(
        cursor,
        size,
        period,
        sortType,
        authorId,
        statuses,
        categoryId,
        visibleToUserId,
        tagIds,
        viewerId,
        keyword,
    )

fun TagRepositoryCustom.findAllWithPostCountAfterCursor(
    name: String?,
    lastPostCount: Long,
    lastTagId: UUID,
    limit: Int,
): List<TagWithPostCountProjection> = this.findAllWithPostCountAfterCursor(name, lastPostCount, lastTagId, limit)
