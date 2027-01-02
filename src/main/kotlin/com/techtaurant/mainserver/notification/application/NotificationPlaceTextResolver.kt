package com.techtaurant.mainserver.notification.application

import org.springframework.stereotype.Component

// 알림이 일어난 곳의 이름을 정한다. 글이면 글의 조직이나 글쓴이의 블로그이고, 글이 아니면 알림에 담긴 조직이다.
@Component
class NotificationPlaceTextResolver(
    private val notificationPayloadService: NotificationPayloadService,
) {
    fun resolve(command: NotificationListItemRenderCommand): String? {
        val post = command.target(NotificationTargetKeys.POST) ?: return command.target(NotificationTargetKeys.ORGANIZATION)?.name
        if (post.organizationId != null) {
            return command.findOrganizationOf(post)?.name
        }

        return notificationPayloadService.buildPlainText(USER_BLOG_MESSAGE_KEY, listOf(post.author.name))
    }

    private companion object {
        const val USER_BLOG_MESSAGE_KEY = "notification.place.user-blog"
    }
}
