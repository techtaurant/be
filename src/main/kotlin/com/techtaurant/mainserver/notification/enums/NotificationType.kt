package com.techtaurant.mainserver.notification.enums

enum class NotificationType(
    val category: NotificationCategory,
) {
    POST_COMMENT(NotificationCategory.REPLY),
    COMMENT_REPLY(NotificationCategory.REPLY),
    FOLLOWER_POST(NotificationCategory.FOLLOW),
    FOLLOW(NotificationCategory.FOLLOW),
    POST_LIKE(NotificationCategory.LIKE),
    COMMENT_LIKE(NotificationCategory.LIKE),
    ORGANIZATION_INVITE(NotificationCategory.ORGANIZATION),
    CONTENT_DELETED_BY_ADMIN(NotificationCategory.ORGANIZATION),
    ORGANIZATION_JOIN_REQUESTED(NotificationCategory.ORGANIZATION),
    ORGANIZATION_JOIN_APPROVED(NotificationCategory.ORGANIZATION),
}
