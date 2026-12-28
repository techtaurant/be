package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.organization.application.ContentPermission
import com.techtaurant.mainserver.organization.application.ContentPermissionPolicy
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
    ): ContentPermission {
        if (viewerId == null) {
            return ContentPermission.NONE
        }

        val viewerRole =
            post.organizationId?.let { organizationId ->
                organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, viewerId)?.role
            }
        val isCoauthor = viewerId in postCoauthorRepository.findCoauthorIdsByPostId(post.id!!)
        return ContentPermissionPolicy.decide(post.author.id, post.organizationId, viewerId, viewerRole, isCoauthor)
    }

    // 목록은 글마다 멤버십과 공동 저자 여부를 조회하지 않도록 보는 사람 기준으로 한 번에 읽는다.
    fun getPostPermissions(
        posts: List<Post>,
        viewerId: UUID?,
    ): Map<UUID, ContentPermission> {
        if (viewerId == null) {
            return posts.associate { post -> post.id!! to ContentPermission.NONE }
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
            val isCoauthor = post.id in coauthoredPostIds
            post.id!! to ContentPermissionPolicy.decide(post.author.id, post.organizationId, viewerId, viewerRole, isCoauthor)
        }
    }
}
