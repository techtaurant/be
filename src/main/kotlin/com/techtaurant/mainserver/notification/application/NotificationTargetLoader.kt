package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Component
import java.util.UUID

// 알림 인자에 담긴 대상(사용자·게시글·조직) id를 타입별로 한 번에 조회해 id로 찾을 수 있는 맵으로 돌려준다.
@Component
class NotificationTargetLoader(
    private val userRepository: UserRepository,
    private val postRepository: PostRepository,
    private val organizationRepository: OrganizationRepository,
) {
    fun findUsersById(userIds: Collection<UUID>): Map<UUID, User> {
        if (userIds.isEmpty()) {
            return emptyMap()
        }

        return userRepository.findAllById(userIds.distinct()).associateBy { it.id!! }
    }

    fun findPostsById(postIds: Collection<UUID>): Map<UUID, Post> {
        if (postIds.isEmpty()) {
            return emptyMap()
        }

        return postRepository.findAllById(postIds.distinct()).associateBy { it.id!! }
    }

    fun findOrganizationsById(organizationIds: Collection<UUID>): Map<UUID, Organization> {
        if (organizationIds.isEmpty()) {
            return emptyMap()
        }

        return organizationRepository.findAllByIdIn(organizationIds.distinct()).associateBy { it.id!! }
    }
}
