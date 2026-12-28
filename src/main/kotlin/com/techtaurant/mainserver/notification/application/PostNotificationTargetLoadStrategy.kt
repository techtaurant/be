package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class PostNotificationTargetLoadStrategy(
    private val postRepository: PostRepository,
) : NotificationTargetLoadStrategy<Post> {
    override val key: NotificationTargetKey<Post> = NotificationTargetKeys.POST

    override val targetNotFoundStatus: StatusIfs = PostStatus.POST_NOT_FOUND

    override fun load(targetIds: Collection<UUID>): Map<UUID, Post> {
        if (targetIds.isEmpty()) {
            return emptyMap()
        }

        return postRepository.findAllById(targetIds.distinct()).associateBy { it.id!! }
    }
}
