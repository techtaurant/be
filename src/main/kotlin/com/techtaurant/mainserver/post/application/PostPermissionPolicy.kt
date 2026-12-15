package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * 보는 사람 기준으로 게시물을 고치고 지울 수 있는지 판정합니다.
 * 개인 글은 작성자가 고치고 지우며, 공동 저자는 고치기만 합니다. 조직 글은 그 조직 멤버인 작성자가 고치고 지우고,
 * 그 조직 멤버인 공동 저자는 고치기만 하며, 조직 관리자는 다른 멤버의 조직 글도 지울 수 있습니다.
 * 조직을 떠난 작성자와 공동 저자는 그 조직 글을 고치거나 지울 수 없습니다.
 */
@Component
class PostPermissionPolicy(
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val postCoauthorRepository: PostCoauthorRepository,
) {
    fun getPostPermission(
        post: Post,
        viewerId: UUID?,
    ): PostPermission {
        if (viewerId == null) {
            return PostPermission.NONE
        }

        val viewerRole =
            post.organizationId?.let { organizationId ->
                organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, viewerId)?.role
            }
        val isCoauthor = viewerId in postCoauthorRepository.findCoauthorIdsByPostId(post.id!!)
        return decidePostPermission(post, viewerId, viewerRole, isCoauthor)
    }

    // 목록은 글마다 멤버십과 공동 저자 여부를 조회하지 않도록 보는 사람 기준으로 한 번에 읽는다.
    fun getPostPermissions(
        posts: List<Post>,
        viewerId: UUID?,
    ): Map<UUID, PostPermission> {
        if (viewerId == null) {
            return posts.associate { post -> post.id!! to PostPermission.NONE }
        }

        val organizationIds = posts.mapNotNull { it.organizationId }.distinct()
        val viewerRoleByOrganizationId =
            if (organizationIds.isEmpty()) {
                emptyMap()
            } else {
                organizationMemberRepository
                    .findAllByUserIdAndOrganizationIdIn(viewerId, organizationIds)
                    .associate { member -> member.organization.id!! to member.role }
            }

        val coauthoredPostIds = postCoauthorRepository.findPostIdsByCoauthorIdAndPostIdIn(viewerId, posts.map { it.id!! }).toSet()

        return posts.associate { post ->
            val viewerRole = post.organizationId?.let(viewerRoleByOrganizationId::get)
            post.id!! to decidePostPermission(post, viewerId, viewerRole, post.id in coauthoredPostIds)
        }
    }

    private fun decidePostPermission(
        post: Post,
        viewerId: UUID,
        viewerRole: OrganizationRole?,
        isCoauthor: Boolean,
    ): PostPermission {
        val isAuthor = post.author.id == viewerId
        val isWriter = isAuthor || isCoauthor
        if (post.organizationId == null) {
            return PostPermission(canEdit = isWriter, canDelete = isAuthor)
        }

        val isMemberAuthor = isAuthor && viewerRole != null
        return PostPermission(
            canEdit = isWriter && viewerRole != null,
            canDelete = isMemberAuthor || viewerRole == OrganizationRole.ADMIN,
        )
    }
}

data class PostPermission(
    val canEdit: Boolean,
    val canDelete: Boolean,
) {
    companion object {
        val NONE = PostPermission(canEdit = false, canDelete = false)
    }
}
