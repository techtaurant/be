package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.util.UUID

internal data class PublishTargetVisible(
    override val authorId: UUID,
    override val publishTarget: PostPublishTarget,
    private val currentUserId: UUID?,
) : PostVisibilityScope() {
    override val statuses: List<PostStatusEnum>? = null
    override val visibleToUserId: UUID? = currentUserId
    override val viewerId: UUID? = currentUserId
    override val appliesCategoryFilter: Boolean = true
}
