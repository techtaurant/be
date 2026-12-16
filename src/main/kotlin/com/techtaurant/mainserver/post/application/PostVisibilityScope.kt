package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.util.UUID

internal sealed class PostVisibilityScope {
    abstract val authorId: UUID?
    abstract val statuses: List<PostStatusEnum>?
    abstract val visibleToUserId: UUID?
    abstract val viewerId: UUID?
    abstract val appliesCategoryFilter: Boolean
    open val organizationId: UUID? = null

    fun categoryIdOrNull(categoryId: UUID?): UUID? = categoryId.takeIf { appliesCategoryFilter }

    data class AllVisible(
        private val currentUserId: UUID?,
    ) : PostVisibilityScope() {
        override val authorId: UUID? = null
        override val statuses: List<PostStatusEnum>? = null
        override val visibleToUserId: UUID? = currentUserId
        override val viewerId: UUID? = currentUserId
        override val appliesCategoryFilter: Boolean = false
    }

    data class OwnVisible(
        private val userId: UUID,
    ) : PostVisibilityScope() {
        override val authorId: UUID = userId
        override val statuses: List<PostStatusEnum> = listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE)
        override val visibleToUserId: UUID? = null
        override val viewerId: UUID = userId
        override val appliesCategoryFilter: Boolean = true
    }

    data class AuthorPublic(
        override val authorId: UUID,
        override val viewerId: UUID?,
    ) : PostVisibilityScope() {
        override val statuses: List<PostStatusEnum> = listOf(PostStatusEnum.PUBLISHED)
        override val visibleToUserId: UUID? = null
        override val appliesCategoryFilter: Boolean = true
    }

    // 조직 글 목록은 전체 목록처럼 공개 글과 보는 사람 본인의 비공개 글을 보여 주되, 그 조직 글로 좁히고 조직 카테고리 필터를 적용한다.
    data class OrganizationVisible(
        override val organizationId: UUID,
        private val currentUserId: UUID?,
    ) : PostVisibilityScope() {
        override val authorId: UUID? = null
        override val statuses: List<PostStatusEnum>? = null
        override val visibleToUserId: UUID? = currentUserId
        override val viewerId: UUID? = currentUserId
        override val appliesCategoryFilter: Boolean = true
    }

    companion object {
        fun from(
            currentUserId: UUID?,
            authorId: UUID?,
        ): PostVisibilityScope =
            when {
                authorId == null -> AllVisible(currentUserId)
                currentUserId == authorId -> OwnVisible(authorId)
                else -> AuthorPublic(authorId = authorId, viewerId = currentUserId)
            }
    }
}
