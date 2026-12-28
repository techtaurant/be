package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.util.UUID

// 조직 글 목록은 전체 목록처럼 공개 글과 보는 사람 본인의 비공개 글을 보여 주되, 그 조직 글로 좁히고 조직 카테고리 필터를 적용한다.
internal data class OrganizationVisible(
    override val organizationId: UUID,
    private val currentUserId: UUID?,
) : PostVisibilityScope() {
    override val authorId: UUID? = null
    override val statuses: List<PostStatusEnum>? = null
    override val visibleToUserId: UUID? = currentUserId
    override val viewerId: UUID? = currentUserId
    override val appliesCategoryFilter: Boolean = true
}
